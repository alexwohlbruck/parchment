# 11c · Settings: the remaining pages

11 and 11b built Account, Behavior and Appearance; later features built Navigation (14d, 14e), Ask (19) and the imagery editor (09). Every other page in the Settings list is still a placeholder. This phase fills them in and checks each built page against the web's, section by section.

| Page | Route | Web source |
|---|---|---|
| Connections | `/settings/connections` | `ConnectionsPage.vue`, `components/settings/connections/AssistantConnector.vue`, `components/auth/AccessTokenList.vue`, `CreateAccessTokenDialog.vue`, `ScopePicker.vue`, `services/auth/access-token.service.ts` |
| Integrations, System integrations | `/settings/integrations`, `/settings/system-integrations` | `IntegrationsPage.vue`, `SystemIntegrationsPage.vue`, `components/integrations/*`, `composables/integrations/useIntegrationFilters.ts`, `lib/integrations/integration-permissions.ts`, `services/integrations/integrations.service.ts` |
| Users, Roles, Permissions | `/settings/users`, `/settings/roles`, `/settings/permissions` | `UsersPage.vue`, `RolesPage.vue`, `PermissionsPage.vue`, `components/admin/*Table.vue` |
| User, Role, Permission | `/settings/users/:id`, `/settings/roles/:id`, `/settings/permissions/:id` | `UserDetail.vue`, `RoleDetail.vue`, `PermissionDetail.vue`, `components/admin/*Form.vue`, `AdminChecklist.vue`, `user-actions.ts`, `role-actions.ts`, `services/auth/user.service.ts` |
| Developer | `/settings/developer` | `DeveloperPage.vue` |

Server: `controllers/auth/access-token.controller.ts`, `controllers/integrations/integrations.controller.ts`, `controllers/user/user.controller.ts` and `user.schemas.ts`.

## Scope

**In this phase:**

1. Connections: AI assistants, Connected apps, API keys (list, create, revoke), For developers.
2. Integrations and System integrations: the catalog (search, filters, sort, status), the editor (fields, test, capabilities, save, disconnect) and the OpenStreetMap account.
3. Users & Roles: the users list with invite, the user page with edit and delete; roles with create, edit, delete and permission toggles; permissions with the roles that grant each.
4. Developer, in debug builds only.
5. A section-by-section check of the built pages, with the gaps fixed (*Section check*).
6. Settings search reaches every section the apps now render.

**Not in this phase:**

| What | Why |
|---|---|
| Subscription on Account and on a user's page (`BillingSection`, `UserDetail`'s billing) | Billing has its own spec (11) |
| Import and Export on Account | Library (11) |
| Impersonation | The server allows it only when it runs in development (`IMPERSONATION_ENVS`), and the apps use the hosted server; the web hides it outside dev builds too |
| GPX track simulator, Building lighting, Battery run, Plant season (Developer) | Web-only tools: they drive the browser's geolocation shim, the web map's shading tuner and the browser battery API. The apps' debug launch options cover the same ground (`--simulate`, `--camera`, `FrameCap`) |
| OpenStreetMap OAuth sign-in in the app | OSM editing owns the OSM connection. Until it ships, Connect opens the web's flow (*Integrations*) |

## Who sees what

Pages are listed by `SettingsIndex.groups` (11). The admin pages are under Administration.

| Page | Listed when | Actions gated by |
|---|---|---|
| Connections | always | — (Create key's No rate limit switch: `access-tokens:unlimited`) |
| Integrations | `integrations:read:user` | `integrations:write:user` to open the editor |
| System integrations | `integrations:read:system` or `integrations:write:system` | `integrations:write:system` |
| Users & Roles | any of `users:read`, `roles:read`, `permissions:read` | Users section: `users:read`; Invite: `users:create`; Edit: `users:update`; Delete: `users:delete` (never yourself). Roles: `roles:read`; Create: `roles:create`; Edit and toggles: `roles:write`; Delete: `roles:delete`. Permissions: `permissions:read` |
| Developer | debug builds | — |

**A route is gated like its row.** Opening `/settings/users` (a link, search, `--url`) without the permission shows the app's not-found page, as the web's route guard redirects. Developer is stronger: release builds have no `/settings/developer` route at all, no page and no search entry, on either app (CLAUDE.md, *Dev-only code*):

- **iOS:** `AppRoute.developer`, its parser case, its `SettingsRouteView` case, `DeveloperPage.swift` and the index entry are all inside `#if DEBUG`.
- **Android:** `DeveloperPage.kt` lives in the `debug` source set; `release` has a stub that renders nothing, and `RoutePath.parse` gets `includeDeveloper = BuildConfig.DEBUG` at every call site, so the route is never produced.

`lib/settings/AdminAccess` (both apps) holds the gates as pure functions over the granted set, so they can be tested.

## Connections

Sections in the web's order. Signed-in only, as Settings is.

### AI assistants (`#assistants`, `settings.connections.assistants.title`)

- **Footer:** `…assistants.description`.
- **Connector URL** (`…url.title`), icon `link`: the second line is `<server>/mcp`; a Copy button (`settings.auth.tokens.dialog.copy`). Copying puts it on the clipboard and confirms with `…url.copied`.
- Without `premium:ask`: a row `…needsPremium.title` over `…needsPremium.description`, icon `questionmark.bubble` / `contact_support`.
- With it but Ask off (`AskPreferences.enabled == false`): `…askOff.title` over `…askOff.description`, with a `…askOff.action` button that opens Ask settings.

### Connected apps (`#connected-apps`, `settings.auth.apps.title`)

Shown only when the account has OAuth tokens (`kind == "oauth"`). Each row: the app's name over its usage line (below), icon `powerplug` / `power`. Disconnect (`settings.auth.apps.disconnect`) asks first: `disconnectTitle` with `{name}`, `disconnectDescription`, destructive action `disconnect`.

### API keys (`#access-tokens`, `settings.auth.tokens.title`)

- **Footer:** `…tokens.description`. Personal tokens (`kind == "personal"`), each row the key's name over its usage line, icon `key` / `key`. Empty: `…tokens.empty`.
- **Usage line** (`usageText`), joined with ` · `: `…unlimited` first when `unlimited`; the scope titles (`settings.auth.scopes.<scope>.title`, joined with `, `); `…lastUsed` with `{when}` as relative time, or `…neverUsed`; `…expires` with `{date}` as a medium date, or `…neverExpires`.
- **Revoke** (`…revoke`) asks: `…revokeTitle` with `{name}`, `…revokeDescription`, destructive action `…revoke`. Failure: `…revokeFailed`, and the row stays.
- **New key** (`…tokens.create`) opens the creator:
  - Title `…dialog.title`. Name field (`…dialog.name`, placeholder `…dialog.namePlaceholder`, at most 60 characters).
  - What it can do (`…dialog.scopes`): one checkbox row per scope in `TOKEN_SCOPES` order, its title over its description. The `:read` scopes start checked.
  - Expires (`…dialog.lifetime`): `…lifetimes.30`, `90` (default), `365`, `never`.
  - No rate limit (`…dialog.unlimited`): a switch, only with `access_tokens:unlimited`.
  - The action `…dialog.submit` is enabled when the trimmed name is non-empty and a scope is checked (`canSubmit`). It sends `POST /auth/tokens` `{ name, scopes, expiresInDays: 30 | 90 | 365 | null, unlimited? }`.
  - On success the creator turns into `…dialog.createdTitle` / `…dialog.createdDescription` with the secret in monospace and Copy (`…dialog.copied`), then Done (`general.done`). The list reloads. Failure: `…dialog.failed`.

### For developers (`#developers`, `settings.connections.developers.title`)

- **API docs** (`…docs.title` over `…docs.description`), icon `book` / `menu_book`, opens `<server>/docs` in the in-app browser (`…docs.action`).
- **Rate limits** (`…limits.title` over `…limits.description` with `{count}` = 600, `DEFAULT_RATE_LIMITS.api`), icon `gauge` / `speed`. No control.

## Integrations and System integrations

One catalog, at the user scope on Integrations and the system scope on System integrations (`IntegrationCatalog.vue`).

### Loading

`GET /integrations/available` (definitions) and `GET /integrations/configured` (records), together, when the page opens and on pull to refresh. While both load: a spinner. Failure: "Can't connect" with Retry (01). The configured list also updates the app's `IntegrationsStore`, so Timeline and Ask see a change at once.

**Entries** (`allIntegrations`): one per record at its scope (`recordScope`: the definition's only scope, else user when the record has a `userId`), plus one empty entry per scope the integration offers and isn't configured at. The page shows the entries at its own scope.

### Degraded banner

When any configured entry at this scope is marked degraded (`IntegrationsStore.degraded`), a warning above the list: `settings.integrations.degraded.bannerTitle` with `{names}` (comma-joined, plural by count) over `…bannerBody` (plural by count).

### Search, filter and sort (`useIntegrationFilters`)

- **Search:** `settings.integrations.searchPlaceholder`. Matches the name or description, ignoring case and diacritics, every word of the query (the apps' stand-in for `fuzzyFilter`, see *Known gaps*).
- **Capabilities:** the capabilities offered at this scope, by translated label (`settings.integrations.capabilities.<id>`), multi-select. An entry must have every selected one.
- **Cost** (Free, Paid), **Hosting** (Cloud, Self-hosted), **Status** (Connected, Not connected), **Encryption** (Server-managed, End-to-end encrypted): one value each at most; picking a value replaces the previous one. Labels `settings.integrations.filter.*`, group titles `…filter.cost`, `…hosting`, `…status`, `…encryption`; capabilities' group is `…capabilities.title`.
- Encryption matches `supportedSchemes` (default `["server-key"]`): `e2ee` needs `user-e2ee`, `server` needs `server-key`.
- **Clear all** (`…filter.reset`) clears every filter, not the search.
- **Sort** (`…sort.label`): Popularity (the server's order), Alphabetical (default), Date modified (records' `updatedAt`, newest first, unconfigured last); ascending by default, a second pick of the same field flips the direction.
- **Empty:** `…noResults` with a query or filter, else `…noAvailable`.
- `?capability=a,b` preselects capabilities, and `?integration=<id>` seeds the search with that integration's name, as on the web.

### Rows

Each entry is a row (not the web's tile grid):

- **Leading:** a 40 pt/dp rounded tile in the integration's `color` with its logo in white: `<server>/data/integration-icons/<icon>.png`, a 96 px white template the app tints. Until it loads, or without an `icon`, the name's initial.
- **Title:** the name. **Second line:** `settings.integrations.descriptions.<id>`, two lines at most.
- **Status**, in the trailing position as text: `…filter.notConnected` (no record), `…filter.disabled` (a record whose capabilities are all off), `…degraded.label` (in the warning colour) or `…filter.connected`. Paid and cloud show as `…filter.paid` / `…filter.cloud` in the second line's end (`· Paid · Cloud`).
- **Disabled** (dimmed, not tappable) without the scope's write permission (`canConfigureScope`). A `user-e2ee` integration before identity setup is tappable but explains: `…scheme.setupRequired` with the action `…scheme.setupRequiredAction`, which opens Account at `#identity`.

### The editor (`IntegrationForm.vue`)

Tapping an entry opens the editor: `settings.integrations.configure` (`{name}`) when unconfigured, `…edit` when configured; under the title, `…descriptions.<id>`.

1. **View docs** (`…viewDocs`) opens `https://docs.parchment.app/usage/integrations/<id>` in the in-app browser.
2. **End-to-end note** for `user-e2ee`: `…scheme.endToEnd.formNote`.
3. **Fields** from the schema (`config-schemas.ts`, ported as `IntegrationSchemas`): one per key, in the schema's order. Each has a label (`settings.integrations.fields.<field>.label`), an optional description (`….description`), a kind and its rules:

   | Kind | Control | Validation |
   |---|---|---|
   | text | text field | required unless optional |
   | url | URL keyboard, no autocorrect | a valid `http(s)` URL (`…validation.url`); `whitelabelUrl` also `https` (`…validation.https`) |
   | secret | secure field with show/hide (`general.showPassword` / `hidePassword`) | required unless optional |
   | choice | menu (`server`: Production, Sandbox, Custom) | — |

   Required and empty: `…validation.required`. Defaults (`nominatim`, `overpass`, `graphhopper`, `barrelman`, `axiom` hosts, OSM `server`) fill new forms. GraphHopper needs a host or an API key (`…validation.hostOrKey`). OSM's Custom server URL shows, and is required, only when Server is Custom. A new OSM system integration prefills Redirect URI with `<server, https>/integrations/osm/callback`. Values are trimmed on save and test.

4. **Test connection** (`…test.title` over `…test.description`, button `…test.button`): enabled while the fields are valid. Sends `POST /integrations/test` `{ integrationId, config }`. Success: `…test.success`, clears the integration's degraded mark, and turns on every capability if none is on. Failure: the server's `message` or `…test.failure`.
5. **Enabled** (`general.enabled`) and **Capabilities** (`…capabilities.title`): a master switch (on when any capability is) and one switch per capability. Locked until a successful test, except on a configured integration whose fields haven't changed.
6. **Save** (`general.save`) is enabled when the fields are valid and, for a new integration or changed fields, the last test passed (`isValid`). Changing a field after a test clears the test.
   - New, server-key: `POST /integrations` `{ integrationId, config, capabilities, scope }`.
   - New, user-e2ee: `POST /integrations` `{ integrationId, config: {}, capabilities, scheme: "user-e2ee" }`, then seal the config as the personal blob `integration-config:<id>` (`PUT /users/me/blobs/:type`); if that fails, `DELETE /integrations/:id` and report the failure.
   - Configured: `PUT /integrations/:id` `{ config, capabilities }`; for user-e2ee, the blob carries the config and `PUT` only the capabilities.
   - A configured server-key integration is opened with its full config from `GET /integrations/:id` first.
   - After saving: refetch the configured list, clear the degraded mark, close, and confirm with `…updated` / `…created` (`{name}`).
7. **Disconnect** (`settings.integrations.osm.disconnect`, destructive), on a configured integration: `GET /integrations/:id/dependents` (ignored on failure), then a confirmation `…disconnect.title`, `…disconnect.description` (`{name}`) plus, with dependents, `…disconnect.dependentsWarning` (`{count}`, `{names}`). Confirming sends `DELETE /integrations/:id`, refetches and confirms with `…disconnect.success`.

### OpenStreetMap account (`authType == "oauth2"`)

- **Configured:** the editor shows the account instead of fields: the OSM avatar (`osmProfileImageUrl`) or initial, `osmDisplayName`, and View OSM profile (`…osm.viewProfile`, `<server>/user/<name>`); the capability switches; Save sends only `capabilities`; Disconnect as above.
- **Not configured:** Connect opens the web's Integrations page at this integration in the in-app browser, where the web's OAuth flow runs; the list refetches when it closes.

## Users & Roles

`/settings/users` is the page; Roles and Permissions are its rows, as on the mobile web.

### Users (`#users`, `UserTable.vue`)

- **Navigation:** rows for Roles (`settings.users.roles.title`, with `roles:read`) and Permissions (`…permissions.title`, with `permissions:read`) at the top.
- **List** (with `users:read`): `GET /users?page&limit=25`, the next page loaded as the list scrolls to its end; pull to refresh. Each row: avatar (32), the full name, or the email when there's no name; second line the email (when a name shows), the role names and `settings.users.users.sessions` (plural `{count}`), joined with ` · `; trailing `…status.invited` for users without `onboardingCompletedAt`. Tapping opens the user.
- **Swipe / context menu:** Delete (with `users:delete`, not yourself).
- **Invite** (`…users.invite`, with `users:create`, a toolbar `+`): Email (`…users.email`, `…users.emailInvalid` when it doesn't look like one), and Roles (with `users:update`, any role; otherwise only `user` and roles you hold; hidden when there is nothing to pick). `user` is preselected. The action `…users.inviteAction` sends `POST /users` `{ email, roles }`; success `messages.invitationSent` with `{email}`; failure: the server's message or `…users.inviteFailed`.
- **Live:** `user:profile-updated` refetches the page (13a).

### User (`/settings/users/:id`, `UserDetail.vue`)

`GET /users/:id` with `GET /users/roles`. Not found: `…users.notFound`.

- **Header:** avatar (64), name, email, `@alias` when set.
- **Details:** ID (`…detail.id`, monospace, copyable), Created (`…detail.created`, long date or —), Sessions (`…detail.sessions`).
- **Roles** (`…users.roles.title`): the role names, or `…detail.noRoles`.
- **Effective permissions** (`…detail.permissions`, count `…detail.permissionCount`): searchable (`…detail.filterPermissions`), each the name over the id in monospace; `…detail.noPermissions` when none.
- **Edit** (`general.edit`, with `users:update`): `…users.editTitle` (`{name}`). First name and Last name (required, `…validation.required`), Email (valid), and the roles as a multi-select list. Save sends `PATCH /users/:id` `{ firstName, lastName, email, roles }`, then reloads; `…users.updated` or the server's message / `…users.updateFailed`.
- **Delete** (`general.delete`, with `users:delete`, not yourself): a confirmation that needs `delete-user` typed (`settings.users.confirmTyping` with `{value}`): `…users.deleteTitle` (`{name}`, or `…users.thisUser`), `…users.deleteDescription`. `DELETE /users/:id`, then back to the list; `…users.deleted` / `…users.deleteFailed`.

### Roles (`#roles`, `RoleTable.vue`)

- `GET /users/roles`. Each row: the name over the description; trailing `…roles.system` for `isDefault`, else `…roles.custom`; the id in monospace under the description. Tapping opens the role.
- **Create role** (`…roles.create`, with `roles:create`): Name (required), the generated id (`toKebabCase`, shown as `…roles.idPreview` with `{id}`, and `…roles.duplicate` when it's taken), Description, and Permissions as a multi-select list of name over id. Create (`general.create`) sends `POST /users/roles` `{ id, name, description, permissions }`; `…roles.created` / the server's message.
- **Delete** (swipe, with `roles:delete`, custom roles only): type the role's id; `…roles.deleteTitle` (`{name}`), `…roles.deleteDescription` (plural by assigned users, `{count}`). `DELETE /users/roles/:id`; `…roles.deleted` / `…roles.deleteFailed`.

### Role (`/settings/roles/:id`, `RoleDetail.vue`)

`GET /users/roles/:id` with `GET /users/permissions`. Not found: `…roles.notFound`.

- **Header:** name, `…roles.system` for a system role, and the description.
- **Edit** (with `roles:write`, custom roles): `…roles.editTitle`, Name (required) and Description. `PATCH /users/roles/:id`; `…roles.updated` / `…roles.updateFailed`.
- **Delete** (with `roles:delete`, custom roles): as from the list, with the assigned-user count.
- **Permissions:** every permission as a checklist row, the name over the id. Checked when the role has it, or always for `admin`. Locked (not toggleable) for system roles or without `roles:write`, with the footer `…roles.adminAll` (admin) or `…roles.systemLocked` (other system roles). Toggling sends the whole set, `PUT /users/roles/:id/permissions` `{ permissions }`, then reloads; rows are disabled while it saves. Failure: `…roles.saveFailed`.
- **Assigned users** (`…roles.assignedUsers`, with the count), when any: avatar, name over email; tapping opens the user.

### Permissions (`#permissions`) and Permission (`/settings/permissions/:id`)

- **List:** `GET /users/permissions`, each the name over the id in monospace; tapping opens it.
- **Permission:** `GET /users/permissions/:id` with `GET /users/roles`. Header: name and id. Not found: `…permissions.notFound`. **Roles** (`…users.roles.title`, with the count of roles that have it) with the footer `…permissions.rolesHint`: every role as a checklist row, the name over the description, `…roles.system` for system roles; checked when it grants the permission (always for `admin`); locked for system roles or without `roles:write`. Toggling reads the role (`GET /users/roles/:id`), adds or removes this permission and sends `PUT /users/roles/:id/permissions`. Each row also opens its role.

## Developer (debug builds only)

What makes sense in the apps. Sections:

1. **Navigation simulation** (`#gpx-simulator`, `settings.developer.gpxSimulator.title`):
   - Simulate navigation (`…simulateNavigation` over `…simulateNavigationDescription`), a switch. While on, starting guidance drives the route with the apps' synthetic GPS (`RouteDrive`), exactly as the `--simulate` launch option.
   - Playback speed (`…playbackSpeed`): 1×, 2×, 4×, 8×, 16× (default 1×).
   - Stored on the device only (`developer:simulate`, `developer:simulate-speed`), never synced. A `--simulate` launch option wins.
2. **About this page** (`#dev-info`, `…info.title`, footer `…info.description`): `…info.modeTitle` over `…info.modeDescription`; the app's version and build; and the server it talks to.

## Section check of the built pages

Each built page against its web page. Pages and sections owned by another feature (11, *Who owns each page*) are listed only when the owner has shipped.

| Page | Gap | Fix |
|---|---|---|
| Settings search | Only Account, Behavior and Appearance were searchable on iOS, and Android missed Ask; nothing reached Connections, Integrations, Users, Behavior's Location sharing or Account's Identity and Security | Add every section the apps render to `shippedSections` on both: `account.identity`, `account.security`, `behavior.location-sharing`, Navigation's (as Android has), `ask.ask`, `ask.ask-data`, `ask.ask-history`, `ask.ask-key`, `connections.*`, `integrations.integrations`, `system-integrations.system-integrations`, `users.*` |
| Ask (iOS) | Section ids were `data`, `history`, `key`, so a search result and `/settings/ask#ask-data` didn't land | Use the web's ids: `ask-data`, `ask-history`, `ask-key` |
| Ask (both) | `/settings/ask#<section>` dropped the section: the route had none | `AskSettings` carries the section; Android scrolls to it and flashes it, as Behavior does |
| Navigation (iOS) | The guidance section's id was `turn-by-turn`, not the web's `guidance` | Renamed |
| Account (iOS) | Identity and Encryption keys had no ids to land on | `identity`, `security` |
| Behavior (Android) | The landing list skipped Location sharing, so `#units` and `#home-screen` scrolled one section short | Added `location-sharing` |
| Connections, Integrations | `/settings/connections#<section>` and `?capability=` / `?integration=` were dropped | Carried by the routes; Timeline's "Set up" opens Integrations filtered to Location history, Ask's "Add a key" at OpenRouter |
| Users & Roles | Placeholder list | This phase |

The other built pages match the web's sections, except what *Platform differences* in 11, 14d, 14e and 19 already record.

## Data

| Call | Use |
|---|---|
| `GET /auth/tokens` | `[AccessTokenSummary]`: `{ id, kind, name, scopes, hint, unlimited, createdAt, lastUsedAt?, expiresAt? }` |
| `POST /auth/tokens` | Create; returns the summary with `secret` |
| `DELETE /auth/tokens/:id` | Revoke or disconnect |
| `GET /integrations/available` | `[IntegrationDefinition]`: `{ id, name, color, paid, cloud, scope[], capabilities[], configSchema, authType?, supportedSchemes? }` |
| `GET /integrations/configured` | `[IntegrationRecord]`: `{ id, integrationId, userId?, config, capabilities[{id, active}], scheme, encryptedConfig?, updatedAt }` |
| `GET /integrations/:id`, `POST /integrations`, `PUT /integrations/:id`, `DELETE /integrations/:id`, `GET /integrations/:id/dependents`, `POST /integrations/test` | The editor |
| `PUT /users/me/blobs/:type` | A user-e2ee config (13) |
| `GET /users?page&limit`, `POST /users` | Users list, invite |
| `GET /users/:id`, `PATCH /users/:id`, `DELETE /users/:id` | A user |
| `GET /users/roles`, `POST /users/roles`, `GET/PATCH/DELETE /users/roles/:id`, `PUT /users/roles/:id/permissions` | Roles |
| `GET /users/permissions`, `GET /users/permissions/:id` | Permissions |

Types: `server/src/types/access-token.types.ts`, `types/integrations.types.ts`, `controllers/user/user.schemas.ts`. Dates are ISO strings.

## Copy

Keys as in 09: iOS verbatim, Android with `.` → `__`. Existing keys are named above. New keys, all in `en-US.json` and `es-ES.json`:

| Key | English |
|---|---|
| `settings.users.confirmTyping` | Type {value} to confirm |
| `settings.users.users.invite` / `.inviteAction` / `.inviteFailed` | Invite user / Send invite / Couldn't send the invite |
| `settings.users.users.email` / `.emailInvalid` | Email / Enter a valid email |
| `settings.users.users.status.invited` | Invited |
| `settings.users.users.sessions` | {count} session \| {count} sessions |
| `settings.users.users.empty` / `.notFound` / `.thisUser` | No users / User not found / this user |
| `settings.users.users.editTitle` / `.updated` / `.updateFailed` | Edit {name} / User updated / Couldn't update the user |
| `settings.users.users.deleteTitle` / `.deleteDescription` | Delete {name}? / This permanently removes the user and signs them out everywhere. |
| `settings.users.users.deleted` / `.deleteFailed` | User deleted / Couldn't delete the user |
| `settings.users.detail.id` / `.created` / `.sessions` | ID / Created / Sessions |
| `settings.users.detail.noRoles` / `.permissions` / `.permissionCount` | No roles / Effective permissions / {count} permission \| {count} permissions |
| `settings.users.detail.filterPermissions` / `.noPermissions` | Filter permissions / No permissions |
| `settings.users.roles.create` / `.created` / `.idPreview` / `.duplicate` | Create role / Role created / ID: {id} / A role with this ID already exists |
| `settings.users.roles.system` / `.custom` | System / Custom |
| `settings.users.roles.editTitle` / `.updated` / `.updateFailed` | Edit role / Role updated / Couldn't update the role |
| `settings.users.roles.deleteTitle` / `.deleteDescription` | Delete "{name}"? / This permanently removes the role. \| This permanently removes the role from {count} user. \| This permanently removes the role from {count} users. |
| `settings.users.roles.deleted` / `.deleteFailed` / `.notFound` | Role deleted / Couldn't delete the role / Role not found |
| `settings.users.roles.adminAll` / `.systemLocked` / `.saveFailed` | Administrators have every permission / Built-in roles can't be changed / Couldn't change the role's permissions |
| `settings.users.roles.assignedUsers` | Assigned users |
| `settings.users.permissions.rolesHint` / `.notFound` | Roles that include this permission. Built-in roles can't be changed. / Permission not found |
| `settings.integrations.fields.<field>.label` (and `.description` where the web has one) | the web's `config-schemas.ts` labels and descriptions, for `apiKey`, `mapKey`, `accessToken`, `apiToken`, `host`, `url`, `model`, `whitelabelUrl`, `widgetSecret`, `server` (+ `.values.production` / `.sandbox` / `.custom`), `customServerUrl`, `clientId`, `clientSecret`, `redirectUri`, `routingHost`, `routingApiKey`, `endpoint`, `dataset`, `signerClientId` |
| `settings.integrations.validation.required` / `.url` / `.https` / `.hostOrKey` | Required / Enter a valid URL / Use an https URL / Enter a host or an API key |
| `settings.integrations.fields.reasoningEffort.label` / `.description` (+ `.values.minimal` / `.low` / `.medium` / `.high`) | Thinking / Less thinking answers faster (Minimal / Low / Medium / High); unset reads as Minimal, the server's default |
| `settings.integrations.fields.model.recommended` / `.other` / `.search` / `.custom` / `.empty` / `.free` / `.price` | The model picker (`SearchPicker.vue`): Recommended / Other / Search models / Use {id} / No models match / Free / ${price}/M. Models from `GET /integrations/openrouter/models`, the four recommended ones first, the rest under their lab A–Z with Other last; a typed id containing `/` is offered as Use {id} |
| `settings.integrations.osm.connect` | Connect |

## Components

### iOS

- **Lists:** `Form` / `List` in the inset-grouped style, rows with `SettingsItem` (the accent symbol column, 11) and `LabeledContent`. HIG: [Lists and tables](https://developer.apple.com/design/human-interface-guidelines/lists-and-tables).
- **Catalog:** `.searchable` in the navigation bar; Filter and Sort as toolbar `Menu`s with `Toggle`s and `Picker`s (a filter count badge on the icon via `.badge`); capability chips are not drawn (they're in the Filter menu). HIG: [Searching](https://developer.apple.com/design/human-interface-guidelines/searching), [Menus](https://developer.apple.com/design/human-interface-guidelines/menus).
- **Editors** (integration, token, invite, user, role): sheets with a `Form`, Cancel (`.cancellationAction`) and the primary action (`.confirmationAction`); disconnect and delete as a destructive button at the bottom. HIG: [Sheets](https://developer.apple.com/design/human-interface-guidelines/sheets).
- **Confirmations:** `confirmationDialog` for revoke and disconnect; type-to-confirm deletes are an `alert` with a `TextField`, the destructive button disabled until it matches. **Results:** alerts for failures; successes show through the list (iOS has no toasts).
- **Checklists:** rows with a trailing checkmark (`checkmark` in the accent colour), as iOS Settings' choice lists; locked rows are dimmed. **Monospace** ids: `.monospaced()` footnote.
- **Web pages** (docs, OSM connect): `SFSafariViewController`.

### Android

- **Lists:** the compact segmented rows (11), 48 dp, in a `LazyColumn`. M3: [Lists](https://m3.material.io/components/lists/overview).
- **Catalog:** an M3 `SearchBar`-style field under the top bar, `FilterChip`s for the five filter groups (each opens its menu), and a sort `IconButton` menu with radio items. M3: [Chips](https://m3.material.io/components/chips/overview), [Menus](https://m3.material.io/components/menus/overview).
- **Editors:** full-screen dialogs with a close icon and the primary action as a text button in the top bar. M3: [Dialogs](https://m3.material.io/components/dialogs/overview) (full-screen).
- **Confirmations:** `AlertDialog`s, error-coloured confirm; type-to-confirm with an `OutlinedTextField`. **Results:** `Snackbar`s.
- **Checklists:** rows with a trailing `Checkbox`. **Web pages:** Custom Tabs.

## Fixtures

`--admin-fixture` (debug only): signs in a fixture admin holding every permission, and answers every call in this phase from fixture data (users over two pages, the four default roles plus a custom one, the permission list, a catalog of integrations with one degraded, Dawarich unconfigured, OSM account connected, two API keys and one connected app). Writes change only the fixture. Screenshots and checks against admin data use it; the production API is never written to.

## Acceptance checks

1. **Gating:** without `users:read` / `roles:read` / `permissions:read`, Users & Roles isn't listed, search for "roles" finds nothing, and `/settings/users` shows not found. With only `roles:read`, the page shows only the Roles row. A release build has no Developer row and `/settings/developer` is not found (verified in the release variant's unit test of the route parser).
2. **Connections:** Copy puts `<server>/mcp` on the clipboard. A new key with no scopes can't be created; one with a name appears in the list with "Search places, Plan trips, Check the weather, See your library · Never used · Expires …" and its secret is shown once.
3. **Catalog:** "dawarich" finds Dawarich; Status: Connected shows only configured entries; Alphabetical descending reverses the list; the degraded integration shows "Not responding" and the banner.
4. **Editor:** an empty required field keeps Test disabled; an invalid URL shows "Enter a valid URL"; Save stays disabled until Test passes; changing a field after a pass disables Save again; a configured integration opened without changes can save capability changes without a test.
5. **Users:** scrolling past 25 loads page 2; Invite with "nope" shows "Enter a valid email"; Delete needs `delete-user` typed; you can't delete yourself.
6. **Roles:** Create role "Beta testers" shows "ID: beta-testers"; a system role's permissions are locked with "Built-in roles can't be changed"; toggling a custom role's permission sends the full set.
7. **Permission:** toggling a custom role adds the permission to it; Administrator is checked and locked.
8. **Developer:** Simulate navigation on, then starting guidance drives the route; off, it uses real GPS.
9. **Unit tests** cover the gates (`AdminAccess`), the catalog filters and sort, entries per scope, the schema validation (required, URL, https, host-or-key, OSM custom server), role id generation and duplicate check, the invite and user-edit validation, the token usage line and `canSubmit`, and the shipped-section list.

## Screenshots

Phone and tablet, light and dark, with `--admin-fixture`. Shots in `/tmp/parchment-native/11c/<platform>/`.

| Name | State |
|---|---|
| `connections` | Connections |
| `connections-new-key` / `connections-key-created` | the creator; the created key |
| `integrations` / `integrations-filter` | the catalog; the Filter menu open |
| `integration-editor` | Dawarich's editor |
| `system-integrations` | System integrations |
| `users` / `user` / `user-edit` | the list; a user; the editor |
| `roles` / `role` / `role-create` | the list; a custom role; Create role |
| `permissions` / `permission` | the list; a permission's roles |
| `developer` | Developer |

## Platform differences

- **Rows, not tiles.** The web's integration tiles and admin data tables become list rows on both apps, as iOS and Android Settings list accounts and apps. The status dot becomes text in the trailing position.
- **Logos come from the server.** Definitions name a logo slug (`icon`); the server serves it at `/data/integration-icons/<slug>.svg` (the web masks it) and `.png` (the apps tint it). `scripts/export-integration-icons.ts` writes both from `simple-icons`, so no client bundles brand glyphs.
- **Capability chips** are only in the Filter menu on iOS; Android shows filter chips per group, as Google apps filter lists.
- **OpenStreetMap connect** opens the web's flow in the in-app browser until OSM editing brings the app's own.
- **Developer** has only Navigation simulation and About this page (*Scope*).
- **Confirmations** are the app's banner on iOS (`BannerStore`) and a snackbar on Android, as the web's toasts.
- **More users** load as the iOS list scrolls to its end; Android shows a More row at the end, since its settings sections draw as one block.
- **Developer's playback speed** multiplies route time on iOS (`--simulate`'s meaning) and a 50 km/h drive on Android (`SimulatedLocation` takes metres a second).
- **A permission's roles** open their role from the row's context menu on iOS; on Android the row only toggles.

## As built

**iOS** (`views/settings/pages/`, `components/admin/`, `components/integrations/`, `components/settings/connections/`):

- Pages: `ConnectionsPage`, `IntegrationCatalogView` (both scopes), `UsersPage`, `UserDetail`, `RolesPage`, `RoleDetail`, `PermissionsPage`, `PermissionDetail`, `DeveloperPage` (whole file in `#if DEBUG`). Editors: `AccessTokenCreator`, `IntegrationEditor`, `InviteUserSheet`, `UserEditor`, `RoleEditor`; `TypeToConfirm`, `ChecklistRow`, `LoadStateRow`.
- Logic in `lib/`: `settings/AdminAccess`, `admin/AdminForms`, `integrations/IntegrationCatalog`, `IntegrationSchemas`, `IntegrationForm`, `auth/AccessTokenFormat`. Services: `user/AdminService`, `integrations/IntegrationsService`, `auth/AccessTokenService`, picked by `settings/SettingsBackends`.
- `Router.push` sends a settings route the user may not open to Not found. `AppRoute.developer` and its parser, path, container and page cases are all `#if DEBUG`; the Release configuration builds without them.
- Developer's switch is `DeveloperSettings` (debug only), read by `GuidanceStore` where `--simulate` was.
- Debug launch options: `-admin-fixture YES`, `-settings-sheet new-key|invite|edit|create|editor:<id>`.

**Android** (`views/settings/pages/`, `components/admin/`, `components/integrations/`, `components/settings/connections/`):

- The same pages and editors; editors are full-screen dialogs (`components/settings/EditorDialog`).
- `RouteContent` draws Not found for a settings route the user may not open. `DeveloperPage` lives in `src/debug`; `src/release` (shared with `profile` through `sourceSets`) has a stub that draws nothing, and `RoutePath.parse` defaults `includeDeveloper` to `BuildConfig.DEBUG`.
- Developer's switch is `stores/developer/DeveloperSettings`, applied at launch in debug builds only.
- Debug launch options: `--ez admin-fixture true`, `--es settings-sheet …`.

**Both:** `ConfiguredIntegration` gained `id`, `userId` and `updatedAt`; the editor writes `IntegrationsStore`'s degraded marks and refreshes the configured list through `LayersStore`.

**Not run live:** every write (create, update, delete, invite, test, revoke, blob sealing) ran only against the fixture; nothing was written to production. The OSM connect hand-off to the web and the API docs link were not opened. On iPad, a deep link to a nested settings page (`/settings/roles/<id>`, and the existing `/settings/account#passkeys`) doesn't open Settings at all; this predates 11c (24b's split view).

## Known gaps

- **Search** in the catalog matches words, not `fuzzysort`'s typo tolerance.
- **The web's admin pages are in English** (`UserTable.vue`, `UserDetail.vue`, `RoleTable.vue`, `RoleDetail.vue`, `PermissionDetail.vue`, the forms and `user-actions.ts` / `role-actions.ts`). The apps use the new keys; the web should too.
- **Integration field labels on the web** (`config-schemas.ts`) are English literals; the new `settings.integrations.fields.*` keys are there for the web to adopt.

## Open questions

1. Should Developer gain a native GPX replay (feeding a recorded track as location while not navigating)? The apps can read GPX (`GeoRead`) but have no location-source override outside guidance.
2. The web's permission-detail copy ("Select which roles include this permission…") is a "Choose this if…" sentence; the apps use the shorter `rolesHint`. Should the web follow?
