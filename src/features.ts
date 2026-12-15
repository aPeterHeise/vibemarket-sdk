import { type Transport, VibeError } from "./index.js";

export const privacyCenter = "https://vibemarket.pheise.de/account#connections";
export type FeatureRequest = {
  status: "pending";
  id: string;
  expiresAt: number;
};
export type FeatureResult =
  | { status: "pending" | "declined" }
  | {
      status: "completed";
      id: string;
      items: Record<string, string | number>[];
    };

function ticket(id: string) {
  if (!/^[\w-]{43}$/.test(id)) throw new TypeError("Invalid transfer ID");
  return id;
}

/** Bind to one identity-only Vibe ID session. Decisions happen on the dashboard. */
export class FeatureClient {
  #closed = false;
  constructor(
    private readonly did: string,
    grantedScope: string,
    private readonly send: Transport,
  ) {
    if (
      !/^did:[a-z0-9]+:[A-Za-z0-9._:%-]+$/.test(did) ||
      grantedScope !== "atproto"
    )
      throw new VibeError(403, "ScopeMismatch");
  }
  close() {
    this.#closed = true;
  }
  async #call(body: object) {
    if (this.#closed) throw new VibeError(403, "Closed");
    const response = await this.send("/vibe/features", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      redirect: "error",
      cache: "no-store",
      body: JSON.stringify({ v: 1, ...body }),
    });
    const data = await response.json().catch(() => null);
    if (this.#closed) throw new VibeError(403, "Closed");
    if (!response.ok)
      throw new VibeError(
        response.status,
        response.status === 403 ? "AccessDenied" : "Unavailable",
      );
    if (data?.v !== 1 || data.did !== this.did)
      throw new VibeError(502, "InvalidResponse");
    return data;
  }
  async request(feature: string, version = 1): Promise<FeatureRequest> {
    if (
      !/^[a-z][a-z0-9.-]{0,62}$/.test(feature) ||
      !Number.isSafeInteger(version) ||
      version < 1
    )
      throw new TypeError("Invalid feature");
    const data = await this.#call({ action: "request", feature, version });
    if (data.status !== "pending" || !Number.isSafeInteger(data.expiresAt))
      throw new VibeError(502, "InvalidResponse");
    return {
      status: data.status,
      id: ticket(data.id),
      expiresAt: data.expiresAt,
    };
  }
  async redeem(id: string): Promise<FeatureResult> {
    const data = await this.#call({ action: "redeem", id: ticket(id) });
    if (data.status === "pending" || data.status === "declined")
      return { status: data.status };
    if (
      data.status !== "completed" ||
      data.id !== id ||
      !Array.isArray(data.items) ||
      !data.items.length
    )
      throw new VibeError(502, "InvalidResponse");
    return { status: data.status, id, items: data.items };
  }
  async deletions(): Promise<string[]> {
    const data = await this.#call({ action: "deletions" });
    if (!Array.isArray(data.ids)) throw new VibeError(502, "InvalidResponse");
    return data.ids.map(ticket);
  }
  async confirmDeletion(id: string) {
    const data = await this.#call({
      action: "confirmDeletion",
      id: ticket(id),
    });
    if (data.status !== "confirmed")
      throw new VibeError(502, "InvalidResponse");
  }
}
