# NeoDesk

NeoDesk is an Android copilot for an enterprise's own employees. It streams answers from a company AI gateway, searches documents that stay indexed on the device, runs IT actions only after confirmation, and masks personal data before a prompt leaves the phone.

Package: `com.neodesk.app`  
Deep links: `neodesk://app/...`  
Min SDK 26 · target SDK 36

## Install

Download the latest APK from [GitHub Releases](https://github.com/michaelsam94/NeoDesk/releases). Each push to `main` builds `NeoDesk.apk` and attaches it to a new release. The file is signed with the Android debug key so it can be sideloaded for testing. It is not a Play Store upload.

On the phone, allow installation from the browser or files app, then open the APK.

## What the app does

### Sign-in and company setup

Employees sign in with corporate SSO (OpenID Connect, authorization code and PKCE) through AppAuth. Group IT can push the gateway URL, tenant, allowed tools, PII policy, certificate pins, and related settings with Android Enterprise managed configuration.

A debug build with no managed configuration opens a local preview session so the app can be tried without an identity provider. A release build without that configuration shows a managed-config error instead of inventing a gateway.

Before the first message, a data-use screen explains what is sent to the company gateway. **Use offline only** keeps routing on the device and disables cloud tools.

### Chat

Conversations and messages live in an encrypted Room database. Answers stream token by token. You can stop generation; the partial answer is kept. History stays on the device and is searchable.

In a debug preview the stream is generated on the device. With a real gateway, the app uses server-sent events, or a WebSocket when managed config selects that transport.

### Documents on the device

Upload PDF, DOCX, or plain text through the system file picker. No storage permission is required. Text PDFs are read with PdfBox. DOCX is read from the document XML inside the zip. Scanned pages fall back to a page label when no text layer is present.

Documents are split into overlapping chunks, embedded on device when the embedding model is installed, and searched with a mix of vector similarity and full-text search. Deleting a document removes its chunks and embeddings. Indexing runs in the background and can be cancelled from the notification.

### Online, on-device, and extractive answers

The app picks a route from connectivity, the offline-only preference, document sensitivity, and whether a local model is installed:

| Situation | Answer |
|---|---|
| Online, and the content is allowed to leave the device | Cloud model through the company gateway |
| Offline, local-only document, or offline-only mode | Cited passages from documents on this device |

The release APK does not bundle the MediaPipe model runtime. That runtime is what made earlier builds larger than 300 MB. Answers on a phone without a company gateway stay on the device and quote indexed passages.

Documents marked local-only are not sent to the cloud. A blocked prompt (for example a private key) is not sent either.

### Actions

The assistant can propose these tools. Sensitive and critical ones do not run until you confirm them. Unconfirmed requests are never sent from the offline queue.

| Tool | What it does | Confirmation |
|---|---|---|
| Search knowledge | Searches the on-device index | Automatic |
| Check system status | Asks the gateway for service status | Automatic |
| Summarize notes | Drafts a summary | Automatic |
| Draft IT ticket | Posts a ticket through the gateway | Required |
| Schedule follow-up | Opens a prefilled calendar event. The calendar app is the second confirmation. No calendar permission. | Required |
| Password reset request | Posts an access request | Required, and a biometric or device-credential step |

If you confirm a tool while offline, it waits in the outbox and runs after the network returns.

### Privacy guardrail

Before a prompt is sent, the app scans it on the device for emails, phone numbers, payment cards (Luhn), IBANs (mod-97), configured national IDs, high-entropy secrets, and internal hosts. Matches are replaced with tokens such as `‹EMAIL_1›`. The original values stay in encrypted local storage and are restored in the answer you see. The server receives a hash of the mask list, not the values. A private key blocks the send.

### Voice

The mic button is for spoken requests. Transcription prefers the on-device speech recognizer. Voice still goes through the same guardrail and confirmation rules as typed text. Read-aloud speaks the local text and says “redacted” for masked tokens.

### Activity log

Every tool approval, rejection, masking event, route, and sign-in is stored in a hash-chained audit log. Counts and types are kept. Masked values are not. When online, a periodic job uploads the chain to the company gateway.

### Settings

You can turn on device colors (the amber guardrail colors stay fixed), switch to offline only, open the privacy note, and delete local data. Wipe closes the database, removes documents, the offline model, and preferences, and signs you out.

## How it is built

```
Presentation   Compose screens and ViewModels
Domain         Use cases and interfaces, pure Kotlin
Data           Room + SQLCipher, DataStore, OkHttp, WorkManager
```

Features talk to each other only through shared domain interfaces. The UI reads conversations, documents, and the audit log from the local database. The network writes results back into that database.

Background work:

| Job | When it runs |
|---|---|
| Document indexing | When a batch is queued. Shows progress, a Stop action, and opens the indexing screen |
| Offline model download | On unmetered network, with enough storage and battery. Resumes with HTTP range |
| Outbox sync | When the network returns. Runs only calls you already confirmed |
| Audit upload | About every 6 hours, when online |
| Index compaction | About every 24 hours while idle and charging. Deletes stale partial model downloads |

The database passphrase is wrapped by an Android Keystore key. Preferences that hold the session are encrypted with Tink. Backups are disabled.

## Permissions

The app asks only for what a feature needs, and only at the moment of use.

| Permission | Why |
|---|---|
| Internet and network state | Gateway, SSO, and sync |
| Microphone | Optional voice input. The app works without it |
| Notifications | Indexing progress, model download, and queued actions. Optional |
| Foreground service (data sync) | Long indexing and model downloads |
| Biometric | Step-up for critical tools such as a password reset |

It does not request storage, camera, calendar, contacts, location, or exact alarms. File import uses the system picker. Paper scan is meant to use the ML Kit document scanner. Follow-ups use a calendar insert intent.

## Build it yourself

Requirements: JDK 17, Android SDK platform 37.2, and Android build-tools.

```bash
./gradlew :app:assembleProdDebug
```

The debug APK is `app/build/outputs/apk/prod/debug/app-prod-debug.apk`.

```bash
./gradlew :feature:governance:domain:test :feature:agent:domain:test :feature:knowledge:domain:test :feature:settings:domain:test
```

Those tests cover the guardrail, tool confirmation policy, chunking, vector search, and model routing.

## GitHub Actions

`.github/workflows/release-apk.yml` runs on every push to `main` and when you start it by hand. It installs the Android SDK, builds the prod release APK, and publishes `NeoDesk.apk` on a GitHub Release named with the run number.
