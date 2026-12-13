import { browserLogin, privateScope, clubScope } from "../../dist/browser.js";
import { describe } from "../../dist/index.js";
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
  const auth = await browserLogin("atproto " + clubScope + " " + privateScope);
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
  bind("find", () => sdk.findFriend(el("person").value.trim()));
  bind("add", async () => {
    const did = el("person").value.trim();
    if (!confirm("Save " + did + " to your private contacts?"))
      return "Cancelled";
    return (await sdk.addFriendOnce(did)) ?? "Already saved";
  });
  bind("library", () => sdk.openLibrary("running"));
  bind("report", () => sdk.portability("running"));
  bind("friends", () => sdk.friends());
  bind("personal", () => sdk.createPrivateSpace());
  bind("publish", () => sdk.publishSpace(el("club").value, "running"));
  bind("declare", () => sdk.declareGroup());
  bind("board", () => sdk.createPublicBoard());
  bind("logout", async () => {
    await auth.signOut();
    sessionStorage.removeItem("group");
    location.reload();
  });
} catch (e) {
  show(e.message);
}
