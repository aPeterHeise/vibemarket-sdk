import { BrowserOAuthClient } from "@atproto/oauth-client-browser";
import {
  FeatureClient,
  Vault,
  type VaultOptions,
  collections,
  VibeMarket,
  origin,
  groupScope,
  providers,
} from "./index.js";
export { privateScope } from "./index.js";
export const clubScope = `repo:${collections.community} repo:${collections.membership}`;
export async function browserLogin(
  scope: string = "atproto",
  clientId?: string,
  handleResolver = "https://public.api.bsky.app",
) {
  const redirect = location.origin + location.pathname;
  if (!clientId && location.hostname !== "127.0.0.1")
    throw new Error(
      "Use 127.0.0.1 for development or supply an HTTPS client metadata URL",
    );
  const client = await BrowserOAuthClient.load({
    handleResolver,
    clientId:
      clientId ??
      "http://localhost?" +
        new URLSearchParams({
          redirect_uri: redirect,
          scope: [...new Set((scope + " " + groupScope).split(" "))].join(" "),
        }),
  });
  const result = await client.init();
  const session = result?.session;
  let features: FeatureClient | undefined;
  let closed = false;
  function closeFeatures() {
    closed = true;
    features?.close();
  }
  return {
    state: result?.state,
    async features() {
      if (!session || session.serverMetadata.issuer !== providers.vibe)
        throw new Error("Connect a Vibe ID session first");
      const { scope } = await session.getTokenInfo();
      if (closed) throw new Error("Session closed");
      features?.close();
      features = new FeatureClient(
        session.did,
        scope,
        session.fetchHandler.bind(session),
      );
      return features;
    },
    async vault(options: Omit<VaultOptions, "send" | "did" | "grantedScope">) {
      if (!session) throw new Error("Sign in first");
      const { scope: grantedScope } = await session.getTokenInfo();
      return new Vault({
        ...options,
        did: session.did,
        grantedScope,
        send: session.fetchHandler.bind(session),
      });
    },
    sdk: session
      ? new VibeMarket(session.did, session.fetchHandler.bind(session))
      : undefined,
    signIn: (handle: string) => client.signInRedirect(handle, { scope }),
    createAccount: (provider: string) => {
      if (origin(provider) === providers.vibe) {
        location.assign("https://vibemarket.pheise.de/account");
        return Promise.resolve();
      }
      return client.signInRedirect(origin(provider), {
        prompt: "create",
        scope,
        state: "create-account",
      });
    },
    createGroup: (host: string) =>
      client.signInRedirect(origin(host), {
        prompt: "create",
        scope: groupScope,
        state: "create-group",
      }),
    signOut: () => {
      closeFeatures();
      return session?.signOut();
    },
    dispose: () => {
      closeFeatures();
      client.dispose();
    },
  };
}
