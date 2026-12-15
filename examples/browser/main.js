import { browserLogin, privateScope, clubScope } from "../../dist/browser.js";
import { describe, vaultScope } from "../../dist/index.js";
const el = (id) => document.getElementById(id);
let signingOut = false;
function show(data) {
  if (signingOut) return;
  el("output").textContent = JSON.stringify(data, null, 2);
}
function bind(id, fn) {
  el(id).onclick = async () => {
    el(id).disabled = true;
    try {
      show(await fn());
    } catch (e) {
      show(e.message);
    } finally {
      el(id).disabled = false;
    }
  };
}
try {
  const mode = sessionStorage.getItem("mode") || "identity";
  el("mode").value = mode;
  el("mode").onchange = () => {
    sessionStorage.setItem("mode", el("mode").value);
    location.reload();
  };
  const auth = await browserLogin(
    mode === "contacts"
      ? vaultScope("friend", "edit")
      : mode === "legacy"
        ? "atproto " + clubScope + " " + privateScope
        : "atproto",
  );
  const { sdk } = auth;
  if (auth.state === "create-group" && sdk)
    sessionStorage.setItem("group", sdk.did);
  const group = sdk && sessionStorage.getItem("group") === sdk.did;
  // A restored session can have a different grant. Keep sign-out available
  // even when the requested vault cannot be opened.
  let vault;
  el("logout").hidden = !sdk;
  bind("logout", async () => {
    signingOut = true;
    vault?.close();
    el("member").hidden = el("group").hidden = true;
    el("output").textContent = "Signing out…";
    sessionStorage.removeItem("group");
    try {
      await auth.signOut();
    } finally {
      location.reload();
    }
  });
  vault =
    mode === "contacts" && sdk && !group
      ? await auth.vault({
          kind: "friend",
          access: "edit",
          operator: "VibeMarket Playground",
          purpose: "Manage personal contacts",
          review: async (r) =>
            confirm(
              [
                r.operator,
                r.purpose,
                r.did,
                r.destination,
                r.action,
                r.preview,
              ].join("\n"),
            ),
        })
      : undefined;
  if (signingOut) vault?.close();
  el("guest").hidden = !!sdk;
  el("group").hidden = signingOut || !group;
  el("member").hidden = signingOut || !sdk || group;
  el("contacts").hidden = !vault && mode !== "legacy";
  el("legacy").hidden = mode !== "legacy";
  if (mode === "legacy")
    el("personal").textContent = "Create mixed personal Space";
  show(sdk?.did ?? "Select a provider or enter a handle.");
  bind("signup", () => {
    const provider = el("pds").value.trim();
    return auth.createAccount(provider);
  });
  bind("signin", () => auth.signIn(el("pds").value.trim()));
  bind("check", () => describe(el("host").value.trim()));
  bind("create", () => auth.createGroup(el("host").value.trim()));
  bind("memberships", () => sdk.memberships());
  bind("search", () => sdk.searchPeople(el("query").value));
  bind("resolve", () => sdk.resolveHandle(el("query").value));
  async function findContact(did) {
    if (!vault) return sdk.findFriend(did);
    const seen = new Set();
    let cursor;
    do {
      const page = await vault.list(cursor);
      const entry = page.records.find((r) => r.value.subject === did);
      if (entry) return entry;
      cursor = page.cursor;
      if (seen.has(cursor)) throw Error("Repeated cursor");
      seen.add(cursor);
    } while (cursor);
    return null;
  }
  bind("find", () => findContact(el("person").value.trim()));
  bind("add", async () => {
    const did = el("person").value.trim();
    if (vault) {
      if (await findContact(did)) return "Already saved";
      return vault.saveContact(did);
    }
    if (!confirm("Save " + did + " to your private contacts?"))
      return "Cancelled";
    return (await sdk.addFriendOnce(did)) ?? "Already saved";
  });
  bind("library", () => sdk.openLibrary("running"));
  bind("report", () => sdk.portability("running"));
  bind("friends", () => (vault ? vault.list() : sdk.friends()));
  bind("personal", () =>
    vault
      ? vault.create()
      : confirm("Create the mixed personal Space?")
        ? sdk.createPrivateSpace()
        : "Cancelled",
  );
  bind("publish", () =>
    confirm(
      "Publish a public running club named " +
        el("club").value +
        " for " +
        sdk.did +
        "?",
    )
      ? sdk.publishSpace(el("club").value, "running")
      : "Cancelled",
  );
  bind("declare", () =>
    confirm("Publicly announce this group?") ? sdk.declareGroup() : "Cancelled",
  );
  bind("board", () =>
    confirm("Create a publicly readable board?")
      ? sdk.createPublicBoard()
      : "Cancelled",
  );
} catch (e) {
  show(
    e.code === "ScopeMismatch"
      ? "Sign out and grant contact access."
      : e.message,
  );
}
