# Python · A club dashboard in a script

**Start with [Vault and the review flow](privacy.md)** for new private features. The direct client examples below demonstrate lower-level APIs. They do not enforce user review. The legacy personal library shares a single read boundary across all categories and contacts.

**Recommended provider** · [Create a Vibe ID](https://vibemarket.pheise.de/account), then return here to sign in. Existing Eurosky, Bluesky and self-hosted accounts can use their own [provider or handle](providers.md). Use credentials only with the provider that issued them.

Python 3.10+ and the standard library are enough. Create a virtual environment and install the wheel.

```sh
python3 -m venv .venv
. .venv/bin/activate
python -m pip install https://github.com/aPeterHeise/vibemarket-sdk/releases/download/v0.7.0/vibemarket-0.7.0-py3-none-any.whl
```

## Read existing public memberships

```python
from getpass import getpass
from vibemarket import Client, VIBE

sdk = Client.login(VIBE, input("Test handle: "), getpass("App password: "))
cursor = None
while True:
    page = sdk.memberships(cursor)
    for row in page["records"]:
        print(row["value"]["community"])
    cursor = page.get("cursor")
    if not cursor:
        break
```

Only use this app-password flow for your own public-data scripts. An empty page just means this account has no VibeMarket clubs. Run again after joining a club in the browser.

## Use a signed session in a service

**Legacy migration only.** The following direct client uses the mixed Space. New apps should follow the [dedicated Vault example](privacy.md) for this language.

```python
from vibemarket import Client, PRIVATE_SCOPE, GRAIN, create_group

# Request the personal scope and read access to public memberships
def library(session_did, signed_json):
    sdk = Client(session_did, signed_json)
    # Once on explicit opt-in, call sdk.create_private_space()
    sdk.save("running", meters=5000, seconds=1500, day="2026-06-30")
    return sdk.activities("running")["records"]
```

signed_json(path, body) returns decoded JSON or raises. For a new group call `create_group(GRAIN, authorize)` where authorize returns a signed Client, as in [provider setup](providers.md). Use one client per user. Calls are blocking, so use a worker thread in an async service.

## Open a library

**Deprecated.** Use this section only to migrate existing mixed libraries. For new apps use [Vault](privacy.md) for full access to a dedicated Space or [managed transfers](features.md) for selected records.

After OAuth, read the first pages in a worker thread. Keep each latest page with the signed session.

```python
library = sdk.open_library("running")
first = library.activities
# On demand
more = first.next() if first.next else None
```

Inspect `first.status` and `first.records`. The continuation is absent on a terminal page. Use `library.friends` and `library.memberships` independently.

See [page statuses and privacy](people.md#1-open-the-library) and [all nine schemas](schemas.md).

**Next** · [Find people, add friends and recover memberships](people.md).
