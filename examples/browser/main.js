import { browserLogin, privateScope, clubScope } from "../../dist/browser.js";
import { describe, vaultScope } from "../../dist/index.js";
const el = (id) => document.getElementById(id);
function show(data) {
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
  const vault =
    mode === "contacts" && auth.sdk && auth.state !== "create-group"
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
  const { sdk } = auth;
  if (auth.state === "create-group" && sdk)
    sessionStorage.setItem("group", sdk.did);
  const group = sdk && sessionStorage.getItem("group") === sdk.did;
  el("guest").hidden = !!sdk;
  el("group").hidden = !group;
  el("member").hidden = !sdk || group;
  el("logout").hidden = !sdk;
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
  bind("find", async () => {
    const did = el("person").value.trim();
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
  });
  bind("add", async () => {
    const did = el("person").value.trim();
    if (vault) return vault.saveContact(did);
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
  bind("logout", async () => {
    vault?.close();
    await auth.signOut();
    sessionStorage.removeItem("group");
    location.reload();
  });
} catch (e) {
  show(e.message);
}
