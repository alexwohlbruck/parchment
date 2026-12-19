# Privacy policy

Effective date: December 19, 2026

Parchment is a map app for the web, iPhone, iPad, Mac, Apple Watch, Android and Wear OS. This policy explains what
the hosted Parchment service (`parchment.app`, `map.parchment.app` and `api.parchment.app`) collects, why, who else
sees it, how long we keep it, and how you delete it. It is run by Alex Wohlbruck, an individual in New York, USA
("Parchment", "we").

If you point the app at a Parchment server someone else runs, that server's operator handles your data, and this
policy doesn't cover it.

## The short version

- We collect what the app needs to work, and nothing for advertising. There are no ads, no analytics or tracking
  SDKs, and we don't sell or rent your data.
- Much of your private data is **end-to-end encrypted**: it is locked on your device, and our servers store only
  scrambled data we can't read.
- Your **location history** goes from your phone to your own Dawarich server, not to us.
- You can **delete your account** in the app or on the web, at any time. It happens right away.

## What we collect

### Your account

- **Email address** (required). We use it to sign you in with one-time codes, and so friends can find you.
- **Name** (optional), **profile photo** (optional) and your **username** (`you@parchment.app`). Friends and
  people you share with see these.
- **Passkeys**: we store the public half only. The private key never leaves your device.
- Your **plan**, if you subscribe on the web.

### Places, routes and other things you save

Saved places, collections, routes, trips, canvases and map layers are stored on our servers so they sync across your
devices.

- **Private collections, trips, and the names of routes and canvases are end-to-end encrypted.** We can't read them.
- **Home, Work, and places in collections that aren't private** are stored readable by our servers, including their
  addresses, so we can show them on any device and include them when you share a public link.
- **Vehicles** you add (type, name, and where you last parked) are stored readable.

### Location

The app uses your location when you search nearby, get directions, see departures or weather, ask Ask about where
you are, share your location with friends, or record your location history.

- **Searching and directions.** Your location and the places you search for are sent to our server, which asks
  map data providers (below) on your behalf. Providers don't receive your name, email or account.
- **Sharing with friends.** Your live location is end-to-end encrypted for each friend before it leaves your phone.
  We store only the encrypted copy, and delete it after 24 hours.
- **Your devices.** The Devices list in Lookout shows where each of your devices is. That location, battery level and
  device name are end-to-end encrypted.
- **Location history (Timeline).** When you turn on recording, your phone sends its location straight to your own
  [Dawarich](https://dawarich.app) server. Parchment never stores your location history. When you open Timeline, our
  server fetches it from Dawarich for you and passes it through without keeping it.
- **Background location.** On iPhone, Android and the watches, the app uses location in the background only while
  you navigate, share your location with friends, or record location history, and only after you allow it.

### End-to-end encrypted data

Your encryption keys come from a secret that exists only on your devices, backed up by your recovery words or passkey.
We store the following only in encrypted form and can't read it:

- live location shared with friends, and your devices' locations;
- private collections and the places in them;
- saved trips, and the names, descriptions and icons of routes and canvases;
- recent places and search history;
- Ask conversation history (kept 30 days after you last use a thread by default; you can change this);
- credentials for connected services (Dawarich, your own OpenRouter key);
- collections, routes and maps you share with friends;
- backups of your encryption keys, which only your passkey can unlock.

If you lose every device, your recovery words and your passkeys, we can't recover this data for you.

### Friends and sharing

To connect you with friends we store your friend list, invitations, and which collections you've shared with whom.
Friends on other Parchment servers receive your username and public keys, and the encrypted data you share with
them.

### Ask

When you use Ask, your question, earlier messages in the conversation, the area of the map you're looking at, and
the places and details it looks up (which can include your saved places and vehicles) are sent to
[OpenRouter](https://openrouter.ai) and the AI model it routes to. We don't send your name, email or account id.
Every request tells OpenRouter to use only AI providers that don't train on your prompts and don't keep them after
answering. When Ask searches the web, your search goes to the search provider too. We count how many questions you ask
each month for your plan's allowance.

### Reviews, map notes and edits

- **Reviews** you write are published on [Mangrove](https://mangrove.reviews), an open review network, under your
  Mangrove account and the CC BY 4.0 licence. Anyone can read them.
- **Map notes and edits** go to [OpenStreetMap](https://www.openstreetmap.org) under your OpenStreetMap account and
  are public there. We keep a record of edits you made through Parchment so you can see them.

### Reports and blocks

If you report a review, note, Ask answer or user, we store the report, your reason, and a copy of what you reported
so a moderator can review it, and hide what you reported from you. If you block someone, we store that so their
content stays hidden from you.

### Feedback

Feedback you send, with your name, email and any screenshots you attach, goes to our feedback board, which we run
ourselves. Screenshots are stored as files reachable by link.

### Devices and notifications

For each device you sign in on, we store an app-generated device id, its platform, model, OS and app version, and
the session that signed it in. If you allow notifications, we store the device's push token from Apple or Google.

### Server logs

Our servers keep request logs to run the service and fix problems. Every request records the address, method, time
taken and your app's version and device model. Search text and coordinates can appear in these logs. Requests that
fail or are slow are also logged with your account id, IP address and the request details (passwords, codes and
tokens are removed). Logs are stored with [Axiom](https://axiom.co) and kept for up to 30 days.

### Payments

Subscriptions are sold on our website through [Polar](https://polar.sh), which processes your payment as merchant of
record. We receive your plan and a customer id, never your card details. The apps don't sell anything.

## Who else receives data

We don't sell your data or share it for advertising. These services receive data only to provide the app, and none
of them receives your name or email unless noted.

| Service | What it receives | Why |
|---|---|---|
| Map data providers: OpenStreetMap (Nominatim, Overpass), Foursquare, Geoapify, Transitland, OpenWeatherMap, OpenAQ, NASA FIRMS, LiteAPI, SerpApi | Search text, coordinates, place ids, route points, hotel dates | Search, place details, transit, weather, air quality, wildfires, hotel prices |
| Google Maps Platform, when the server is configured with a Google key | Search text, coordinates, place ids | Search and place details. [Google's privacy policy](https://policies.google.com/privacy) applies |
| GraphHopper, Geoapify routing | Route start, end and stops | Directions |
| OpenRouter and its AI model provider | See [Ask](#ask) | Ask |
| Apple Push Notification service, Firebase Cloud Messaging | A device token and the notification text | Notifications. Notifications don't include names or places |
| [Resend](https://resend.com) | Your email address and the message | Sign-in codes and invitations |
| Polar | Your email and account id at checkout | Subscriptions |
| Axiom | Server logs (see above) | Keeping the service running |
| [Neon](https://neon.com) (EU) | Everything stored in your account, as listed above | Hosting our database |
| Cloudflare R2 (EU) | Profile photos, and encrypted backups it can't read | File storage and backups |
| Feedback board | Your name, email and feedback | Feedback |

Address search (Pelias), routing (MOTIS, Valhalla) and the map engine (Barrelman) run on our own servers, so the
searches and routes they handle don't leave Parchment. Namecheap registers our domain and receives no user data.

Your device also talks directly to some services, which see your IP address and what you're viewing:

- map imagery and terrain tiles (Mapterhorn, USGS, EOX), and place photos (Wikimedia, Foursquare, Google, Mapillary);
- Mapillary, for street-level imagery near a place;
- Mangrove, when you read or write reviews;
- DiceBear, which draws a default avatar from your username when you have no photo;
- Hugging Face, once, to download the on-device voice on iPhone;
- your own Dawarich server, and any custom map sources you add.

We may also disclose data if the law requires it, to protect people from harm, or as part of a merger or sale of the
service, in which case this policy continues to apply to your data.

## How long we keep it

| Data | Kept |
|---|---|
| Your account and everything in it | Until you delete it |
| Live location shared with friends | 24 hours |
| Shared trip links | 30 days |
| Push tokens | Until a device hasn't opened the app for 60 days |
| Sign-in codes | Until used or expired |
| Ask conversation history (encrypted) | 30 days after last use by default, or what you choose |
| Server logs | Up to 30 days |
| Reports you filed | Kept after you delete your account, without your name |
| Database backups | Nightly copies for 30 days, monthly copies for 1 year |
| Feedback posts | Until you ask us to remove them |

## Deleting your account

Go to **Settings → Account → Delete account** in any Parchment app or on the web, confirm, and prove it's you with
your passkey or an emailed code. If you can't sign in, email us from your account's address. [Delete your
account](/delete-account) explains each way. Deletion happens immediately and can't be undone. We delete:

- your account, sessions, devices, push tokens, passkeys and encryption key backups;
- your saved places, collections, routes, trips, canvases, layers, vehicles and preferences;
- your friends, invitations and location sharing, and collections you shared disappear from your friends' lists;
- encrypted data, connected services and their credentials;
- your profile photo file;
- your subscription's customer record at Polar, which cancels the subscription.

We also revoke the OpenStreetMap access Parchment held for you. When you delete your account, we notify the other
Parchment servers you were connected to so they remove you too. Some things stay:

- reviews on Mangrove and edits and notes on OpenStreetMap, which are public under your accounts there;
- copies held by friends on another Parchment server, only if we can't reach it for 6 days to tell it to remove you;
- feedback posts, which you can have removed by emailing us;
- data in your own Dawarich server;
- payment records Polar must keep by law;
- server logs, for up to 30 days, and encrypted backups, for up to a year.

You can also export your data first from **Settings → Account → Export**.

## Your choices and rights

You can see and change your profile, saved places and settings in the app, export your data, and delete your account
at any time. You can turn off location access, notifications and Ask whenever you like.

Depending on where you live, you may have rights to access, correct, delete or move your data, and to object to or
limit how we use it. To use them, contact us (below). We'll answer within 30 days.

If you're in the European Economic Area or the United Kingdom, we process your data because it's needed to provide the
service you signed up for (performance of a contract), to keep the service secure and prevent abuse (our legitimate
interests), and, for optional features such as location history and location sharing, because you turned them on
(consent, which you can withdraw at any time by turning them off). You also have the right to complain to your local
data protection authority.

## Children

Parchment isn't for children under 13, and we don't knowingly collect data from them. If you believe a child under 13
has an account, contact us and we'll delete it.

## Security

All connections use HTTPS. Private data is end-to-end encrypted on your device, and connected-service credentials
held on our servers are encrypted at rest. We back up our database every night, encrypted with a key that is kept
offline, and store the backups with [Cloudflare R2](https://www.cloudflare.com/developer-platform/r2/) in the EU. No
system is perfectly secure; if a breach affects your data, we'll tell you.

## Changes

We'll update this page when what we collect changes, and tell you in the app before a significant change takes
effect.

## Contact

Email [alexwohlbruck@gmail.com](mailto:alexwohlbruck@gmail.com).
