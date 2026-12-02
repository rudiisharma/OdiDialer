# OdiDialer — SIM calling with automatic next call and AUX

Android agent app + static Netlify admin portal + Supabase PostgreSQL/Auth. Intended for authorized business calls only, with an agent present. Uses the device's normal telecom account; the carrier may charge for calls. No VoIP or recording service is included.

## 1. Configure the backend

1. Create a Supabase project. In the SQL Editor run `supabase/schema.sql` once, then `supabase/migrations/002_dialer_aux.sql` once. **For an existing deployment that already has the original schema, run only the migration.** Back up existing data first. The migration is transactional and does not remove lead or call records.
2. In Authentication > Users, create the admin and each agent (disable public sign-ups if this is a private company installation). Copy each user's UUID and create the matching profile using the SQL Editor. Example (replace UUIDs and names):

```sql
insert into public.profiles(id,name,role) values
 ('00000000-0000-0000-0000-000000000001','Administrator','admin'),
 ('00000000-0000-0000-0000-000000000002','Agent One','agent');
```

3. This package is preconfigured for `https://adfkcqxwwlroswihvnug.supabase.co` with the supplied public publishable key in the web and Android build configurations. Never expose service-role or secret keys.
4. GitHub Actions has matching defaults; no repository variables are needed. Remove stale overrides or make them match exactly. See DEPLOYMENT-GUIDE.md for rotation instructions.

## 2. Deploy admin

Push this folder to your own GitHub repository. In Netlify, import that repository and deploy. `netlify.toml` publishes the `web` folder; no frontend build is required. Sign in with an admin account. Upload CSV data using the included `web/sample.csv` format, select agents, confirm the calling authorization, and allocate. Only fresh, normalized numbers are distributed in round-robin order.

In Dialer Settings choose a delay from 1–300 seconds (10 by default). Save. It is global and agents fetch the current value at synchronization (after calls and approximately every 30 seconds while the workspace is open). Admin reports display call metrics, AUX status, total time per AUX reason and today's total AUX time in IST. Refresh to update the snapshot; export includes AUX fields.

## 3. Build and publish the APK

Push to a branch or run the `Android APK` GitHub Actions workflow manually to get a debug test APK in its Artifacts section. For a signed release, create a release keystore locally and securely set repository Actions secrets `ANDROID_KEYSTORE_BASE64`, `ANDROID_STORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`. Keep the same release signing key securely backed up for future upgrades. Push a version tag (for example `v0.2.0`) to build a signed APK and publish `OdiDialer.apk` as a GitHub Release. Debug APKs and release APKs may use different signing keys and cannot necessarily be installed over one another. Keep the repository/release private if distributing internally; never include lead files or secret keys in GitHub.

## 4. Agent operation

- Android 10+; grant the default phone app role, calling/notification permissions and full-screen permission when requested. Configure a default SIM for outgoing calls in Android to avoid a SIM selection prompt at every call. The existing native call screen handles incoming/outgoing calls. Only assigned campaign calls are tracked; personal/manual keypad calls are not tracked.
- Sign in and press Start auto dial, confirm. The first call begins when the workspace is ready. After a confirmed disconnection, the timer starts; the saved result must synchronize before the next call can launch. Completed contacts leave the pending list, with call history preserved. Busy/no-answer calls that Android confirms as ended also count as attempted and leave the queue.
- Pause / AUX stops automatic dialing immediately between calls. Pick Break, Lunch or Bio break. The server records start/end timestamps, and the agent sees elapsed time. On the active-call screen, Stop auto dial after this call stops the next call without disconnecting the current one; then choose an AUX reason on the queue screen. End AUX & resume dialing closes the session and starts a fresh countdown.
- Automatic calls run only from the unlocked, visible agent workspace, not from a background service. Network or permission problems, unconfirmed attempts and empty queues stop or block the sequence; the next call may occur later than the configured delay. Restarting the app requires explicit Start again (existing AUX is restored from the backend). AUX changes require a server acknowledgement; offline timing is not recorded. Keep one active agent device per account; concurrent multi-device campaign dialing is not supported.
- AUX is a recorded break status, not live availability: “No active AUX” does not mean the agent is online. An agent who leaves without ending AUX continues accruing AUX until it is closed. Do not use unverified figures as payroll records.

## 5. Checks and acceptance testing

Locally: `npm test`, `node --check web/app.js`, `bash tests/test-timing.sh` (JDK 17). The timing test is a host-side unit test with a stub clock; it is not an Android instrumentation test. The GitHub workflow runs the Android Gradle build/lint on a configured runner. Test against your Supabase deployment and physical SIM devices before using real contact data.

Acceptance checklist:

- Set 10 seconds in the admin, allocate test contacts to 2 agents, start on a single agent device, answer/end first call. Confirm no next call before 10 seconds; verify the finished call disappears and metrics increment only once. Repeat for unanswered calls.
- Pause at 5 seconds, select each AUX reason, wait beyond the delay, confirm no next call. End AUX, verify a fresh delay, correct agent AUX duration and export. Stop from the in-call screen and confirm no next call.
- Change delay to 20 seconds; after next synchronization confirm timing. Test lost internet, permission revocation, incoming calls, device lock, process restart, empty queue and dual-SIM selection. Confirm failed network synchronization never advances the queue.
- Verify admin-only setting changes and agent access isolation; use separate accounts and test RLS/RPC permissions. Verify old lead/call records remain after migration.

Not yet deployed or tested against a physical phone or live Supabase project. Android/OEM behavior and network latency can affect timing. Ensure appropriate consent, do-not-call handling and telecom compliance before importing real contacts.

## Publishing or repairing an existing GitHub repository

Double-click `Publish-to-GitHub.cmd` from the extracted package. It invokes `Publish-to-GitHub.ps1` to clone your existing repository, copy the explicitly listed project files to its root, and verify the pushed commit contains `.github/workflows/android.yml`. It preserves history and unrelated files. See `DEPLOYMENT-GUIDE.md` for details.
