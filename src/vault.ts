import {
  collections,
  encodeActivity,
  type Activity,
  type Category,
  type Page,
  type Receipt,
  type Transport,
  VibeError,
} from "./index.js";

export type VaultKind = Category | "friend";
export type Access = "read" | "edit" | "publish";
export type Review = Readonly<{
  operator: string;
  purpose: string;
  did: string;
  destination: string;
  collection: string;
  action: "createSpace" | "read" | "save" | "remove" | "publish";
  preview: string;
}>;
export type Reviewer = (decision: Review) => Promise<boolean>;
const policy = "com.atproto.personalspace.policy";
const type = (kind: VaultKind) => "de.pheise.vibemarket.vault." + kind;
const kinds = [
  "running",
  "music",
  "meetup",
  "gaming",
  "learning",
  "dating",
  "secondhand",
  "photography",
  "football",
  "friend",
];
export function vaultScope(kind: VaultKind, access: Access = "read") {
  if (!kinds.includes(kind) || !["read", "edit", "publish"].includes(access))
    throw new TypeError("Unknown vault or access");
  if (access === "publish") {
    if (kind === "dating" || kind === "friend")
      throw new TypeError("Private only");
    return "atproto repo:" + collections[kind] + "?action=create";
  }
  return (
    "atproto space:" +
    type(kind) +
    "?skey=self&collection=" +
    collections[kind] +
    "&action=read_self" +
    (access === "edit" ? "&action=create&action=delete&manage=create" : "")
  );
}
/** The reference provider expands the implicit self authority at token issuance. */
export function matchesVaultScope(
  did: string,
  kind: VaultKind,
  access: Access,
  granted: string,
) {
  if (!/^did:[a-z0-9]+:[A-Za-z0-9._:%-]+$/.test(did)) return false;
  const expected = vaultScope(kind, access);
  const sorted = granted.split(" ").sort().join(" ");
  return [
    expected,
    expected.replace("?skey=", "?authority=" + did + "&skey="),
  ].some((value) => value.split(" ").sort().join(" ") === sorted);
}

export interface VaultOptions {
  did: string;
  kind: VaultKind;
  access: Access;
  operator: string;
  purpose: string;
  grantedScope: string;
  review: Reviewer;
  send: Transport;
}
export class Vault {
  readonly #options: Readonly<VaultOptions>;
  #closed = false;
  constructor(options: VaultOptions) {
    const o = (this.#options = Object.freeze({ ...options }));
    if (
      !/^did:[a-z0-9]+:[A-Za-z0-9._:%-]+$/.test(o.did) ||
      !o.operator.trim() ||
      !o.purpose.trim() ||
      typeof o.review !== "function"
    )
      throw TypeError("Missing review context");
    if (!matchesVaultScope(o.did, o.kind, o.access, o.grantedScope))
      throw new VibeError(403, "ScopeMismatch");
  }
  get space() {
    return (
      "at:space/" + this.#options.did + "/" + type(this.#options.kind) + "/self"
    );
  }
  close() {
    this.#closed = true;
  }
  #check() {
    if (this.#closed) throw new VibeError(403, "Closed");
  }
  async #approve(action: Review["action"], preview: string) {
    this.#check();
    const { did, operator, purpose, kind, review, access } = this.#options;
    if (
      action === "publish"
        ? access !== "publish"
        : access === "publish" || (action !== "read" && access !== "edit")
    )
      throw new VibeError(403, "AccessDenied");
    const choice = await review(
      Object.freeze({
        did,
        operator,
        purpose,
        collection: collections[kind],
        destination: action === "publish" ? "public" : this.space,
        action,
        preview,
      }),
    );
    this.#check();
    if (choice !== true) throw new VibeError(403, "Declined");
  }
  async #rpc<T>(
    method: string,
    params: Record<string, string>,
    body?: string,
  ): Promise<T> {
    this.#check();
    const response = await this.#options.send(
      `/xrpc/com.atproto.${method}${body ? "" : "?" + new URLSearchParams(params)}`,
      body
        ? {
            method: "POST",
            body,
            headers: { "Content-Type": "application/json" },
            redirect: "error",
          }
        : { method: "GET", redirect: "error" },
    );
    const data = await response.json().catch(() => null);
    this.#check();
    if (!response.ok || !data)
      throw new VibeError(response.status, data?.error ?? "InvalidResponse");
    return data;
  }
  async #verify() {
    const data = await this.#rpc<{ space: string; policy?: { $type: string } }>(
      "space.getSpace",
      { space: this.space },
    );
    if (data.space !== this.space || data.policy?.$type !== policy)
      throw new VibeError(403, "UnexpectedSpace");
  }
  #target() {
    return {
      repo: this.#options.did,
      collection: collections[this.#options.kind],
    };
  }
  async create() {
    const body = JSON.stringify({
      spaceType: type(this.#options.kind),
      skey: "self",
      policy: { $type: policy },
    });
    await this.#approve("createSpace", body);
    const result = await this.#rpc<{ space: string }>(
      "space.createSpace",
      {},
      body,
    );
    if (result.space !== this.space)
      throw new VibeError(403, "UnexpectedSpace");
    return this.space;
  }
  async list(cursor?: string) {
    await this.#approve("read", "All own records in this Space");
    await this.#verify();
    return this.#rpc<Page>("space.listRecords", {
      ...this.#target(),
      space: this.space,
      ...(cursor ? { cursor } : {}),
    });
  }
  #encode(value: Activity) {
    if (value.kind !== this.#options.kind) throw TypeError("Wrong category");
    return encodeActivity(value);
  }
  async #write(record: object, publish: boolean) {
    const body = JSON.stringify({
      ...this.#target(),
      ...(!publish && { space: this.space }),
      record,
    });
    await this.#approve(publish ? "publish" : "save", body);
    if (!publish) await this.#verify();
    return this.#rpc<Receipt>(
      publish ? "repo.createRecord" : "space.createRecord",
      {},
      body,
    );
  }
  save(value: Activity) {
    return this.#write(this.#encode(value), false);
  }
  publish(value: Activity) {
    return this.#write(this.#encode(value), true);
  }
  saveContact(subject: string) {
    if (
      this.#options.kind !== "friend" ||
      !/^did:[a-z0-9]+:[A-Za-z0-9._:%-]+$/.test(subject)
    )
      throw TypeError("Expected a contact DID");
    return this.#write(
      {
        $type: collections.friend,
        subject,
        createdAt: new Date().toISOString(),
      },
      false,
    );
  }
  async remove(rkey: string) {
    if (
      !/^[a-zA-Z0-9._~:-]{1,512}$/.test(rkey) ||
      rkey === "." ||
      rkey === ".."
    )
      throw TypeError("Invalid key");
    const body = JSON.stringify({ ...this.#target(), space: this.space, rkey });
    await this.#approve("remove", body);
    await this.#verify();
    await this.#rpc("space.deleteRecord", {}, body);
  }
}
