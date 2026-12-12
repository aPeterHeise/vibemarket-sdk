import { BrowserOAuthClient } from "@atproto/oauth-client-browser";
import {
  collections,
  VibeMarket,
  origin,
  groupScope,
  providers,
} from "./index.js";
export const privateScope =
  "space:de.pheise.vibemarket.personal?manage=create&collection=space.for-my.activity&collection=de.pheise.vibemarket.friend&collection=de.pheise.vibemarket.dating&collection=de.pheise.vibemarket.meetup&collection=de.pheise.vibemarket.music&collection=de.pheise.vibemarket.gaming&collection=de.pheise.vibemarket.learning";
export const clubScope = `repo:${collections.community} repo:${collections.membership}`;
export async function browserLogin(
  scope: string,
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
  return {
    state: result?.state,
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
    signOut: () => session?.signOut(),
    dispose: () => client.dispose(),
  };
}
