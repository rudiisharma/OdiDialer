# OdiDialer deployment — Windows / GitHub / Supabase / Netlify

This guide applies to the included source files. This is an internal Android 10+ SIM-based dialer. It is not a prebuilt APK, and deployment and physical device tests are still required. Use only contacts authorized for the calling purpose, comply with telecom and do-not-call rules, and keep a human agent present. GitHub/Netlify/Supabase plan limits and SIM charges apply.

## 1. Prerequisites

- Accounts at https://github.com, https://supabase.com/dashboard and https://app.netlify.com.
- Install Git for Windows from https://git-scm.com/download/win (keep Git Credential Manager enabled). Open a new PowerShell window and run `git --version`.
- Optional for production signing: install JDK 17 from https://adoptium.net/temurin/releases/ and ensure `keytool` is on PATH. Android Studio is not required for the GitHub-hosted build.
- Extract the ZIP to a folder, e.g. `C:\OdiDialer`. Use the folder that directly contains `.github`, `android`, `supabase`, `web`, `netlify.toml`, and `Publish-to-GitHub.cmd`.
- Keep the repo private for internal distribution. Never store contact lists, employee passwords, a service-role key or a release signing key in the repository.

## 2. Supabase setup

1. Sign in to Supabase and create a new project named `odidialer`. Select an available region close to your users, set a strong database password, and store it privately. Wait for the project to be ready.
2. Open SQL Editor > New query. Open `supabase/schema.sql` locally, copy all its contents into the editor, and run it once. Then create a new query and run all of `supabase/migrations/002_dialer_aux.sql` once. On an existing installation with the original schema already applied, back up the database and run ONLY the migration if not already applied. Never reset production tables just to resolve an already-exists error.
3. Open Table Editor; verify `profiles`, `leads`, `call_events`, `dialer_settings`, `aux_sessions`. Do not disable RLS.
4. Open Authentication > Users > Add user > Create new user (labels may vary). Create an administrator and one or more agents with distinct email addresses and strong passwords. Confirm email addresses using the appropriate dashboard option or email flow. Disable public user signups in Authentication configuration for internal deployment; retain the Email sign-in provider.
5. Run the following in SQL Editor after replacing the example emails with the actual created users' emails. Change display names as required. This looks up each Auth UUID automatically and upserts matching profiles. Run only for accounts you intend to authorize.

```sql
insert into public.profiles (id, name, role)
select u.id, v.name, v.role
from auth.users u
join (values
 ('admin@example.com','Administrator','admin'),
 ('agent1@example.com','Agent 01','agent'),
 ('agent2@example.com','Agent 02','agent')
) as v(email,name,role) on lower(u.email)=lower(v.email)
on conflict (id) do update set name=excluded.name, role=excluded.role;

select p.name,p.role,p.active,u.email
from public.profiles p join auth.users u on u.id=p.id
order by p.role,p.name;
```

If fewer profiles appear than expected, verify the email addresses and that the Auth users exist. The admin panel cannot create Auth users directly in this version. Repeat with additional agent emails to add employees; set `active=false` for a departing employee after operational handover. No user should share an account or device login.

6. This package is already configured for `https://adfkcqxwwlroswihvnug.supabase.co` using your supplied public publishable key. No edits to `web/config.js` are needed. The Android build and GitHub Actions defaults match the web configuration. Never use the database password, secret key or service-role key. Keep RLS enabled and verify policies.
7. If you later change Supabase projects or rotate the public key, update `web/config.js`, `android/app/build.gradle` and `.github/workflows/android.yml` together (including the configuration validation checks); rebuild the APK and redeploy the web panel.

## 3. Publish to GitHub or repair an existing repository

1. Use your existing OdiDialer repository. Only create a private repo at https://github.com/new if you do not already have one.
2. Install Git for Windows and configure your identity (`git config --global user.name "Your Name"` and `git config --global user.email "your-email@example.com"`).
3. Extract this ZIP into a new folder. Double-click `Publish-to-GitHub.cmd` (if Windows blocks the downloaded scripts, inspect them first; then use Properties > Unblock on the trusted ZIP before extracting again, or the manual alternative below). Paste the existing repository HTTPS URL, ending in `.git`, and confirm with Y. Complete Git Credential Manager sign-in if prompted.
4. The script clones the remote into a new sibling folder, copies the listed package files to its root, stages them explicitly, shows the changes, and asks for confirmation before committing and pushing. Existing history and unrelated files remain; matching packaged source files are replaced. It checks that the pushed branch commit contains the workflow. Keep the checkout path shown by the script for later updates and tags. No force push or repository deletion is used. If branch protection prevents a direct push, follow the repository's pull request process instead.
5. On GitHub, open the default branch (usually `main`), then `.github/workflows/android.yml`. The file must be at the repository root, not inside an extra OdiDialer folder. Open Actions; a normal push now triggers the debug APK build. You can also select Android APK > Run workflow.

Manual repair if the source is already present on GitHub: open the repository Code tab, select its default branch, choose Add file > Create new file, enter `.github/workflows/android.yml` as the filename, and paste the full YAML from this ZIP. If it exists, edit the existing file instead. Commit to the default branch (or merge a pull request). The `android`, `web`, `tests`, `package.json` and other project files must already be at the repo root. If they are missing, use the full publisher instead.

GitHub does not accept your account password for HTTPS Git pushes. Use Git Credential Manager browser sign-in or an appropriately scoped token through Git's prompt, never in a source file or remote URL. Tokens used to modify workflow files need workflow write permissions. Enable GitHub Actions in Settings > Actions > General if permitted by your organization. If the publisher reports a failure, retain the checkout for inspection and do not force-push.

## 4. GitHub Actions configuration and test APK

The workflow is preconfigured with your supplied Supabase URL and publishable key. You can skip creating `SUPABASE_URL` and `SUPABASE_KEY` repository variables. If those variables already exist, delete them or ensure they match the configured values exactly; the workflow checks for mismatches before building. Production signing secrets are still required for tagged releases.

A normal branch push starts the debug build automatically. To run it again, go to Actions > Android APK > Run workflow > select the default branch > Run workflow. If Actions is disabled, enable it in repo Settings > Actions > General as permitted by your organization. Wait for green build status. The workflow installs Java 17, Gradle 8.9, Android SDK 35 and runs CSV and timing checks, assembleDebug and lintDebug. Open the completed workflow run > Artifacts > odidialer-apk. Download the artifact ZIP and extract the `app-debug.apk` inside. This is for testing, not stable production updates. The Android app embeds the variables at build time; changing them requires a new APK build.

If it fails, click the failed step and read its first actionable error. Do not disable lint or ignore a failing build blindly. The actual Android build has not yet been verified in GitHub Actions.

## 5. Publish the admin panel on Netlify

1. Sign in at https://app.netlify.com. Choose Add new project > Import a Git repository (or Import from Git) > GitHub. Authorize access to your private repository, and select `odidialer`.
2. Use the repository default branch (usually `main`), leave Base directory blank (root), leave Build command blank, set Publish directory `web`. The included root `netlify.toml` already configures this directory and browser security headers. Do not publish the entire repository or the Android folder. No Netlify environment variables are needed for this static frontend; it imports `web/config.js`.
3. Deploy. Open the generated HTTPS `*.netlify.app` URL. Optional: rename your site/project, or connect a custom domain using Netlify's domain management instructions.
4. Sign in with the Supabase administrator email and password. The page should display all active agents and default 10-second delay. Set any desired delay between 1 and 300 seconds, click Save. Admin reports are snapshots; Refresh updates them.
5. Verify access with a non-admin login attempt, which should be rejected. The UI itself may be publicly reachable; actual data must be protected by authentication/RLS. See https://docs.netlify.com/start/quickstarts/deploy-from-repository/.

## 6. Install test APK and run acceptance tests

1. Transfer `app-debug.apk` to an Android 10+ physical phone. Open the file and allow installation from the specific trusted source (browser/file manager) if Android prompts. Turn off that permission afterward. Do not disable system security checks globally.
2. Open OdiDialer, grant requested phone and notification permissions, and approve the default phone app role. Grant full-screen permission if prompted. Set a preferred outgoing SIM in Android settings (dual-SIM users should avoid "Ask every time"). Ensure working SIM service and internet. This is a replacement dialer; verify ordinary incoming/outgoing calls and know how to restore the original default dialer in Settings > Apps > Default apps > Phone app.
3. Sign in using an active AGENT account, not admin. Use one device per agent account. Assign test contacts only after authorization. Create a CSV in Excel with headers `Business Name,Mobile Number`; format phone numbers as Text before entering them, save as CSV UTF-8, use real consented test numbers (international `+91...` or valid Indian 10-digit mobile numbers). The supplied sample includes a placeholder, not a valid phone number. No more than 10,000 rows and 5 MB per upload.
4. In admin panel choose the CSV, select agents, check the authorization confirmation and Allocate leads. Round-robin distributes new valid unique phone numbers evenly (e.g. 101 valid fresh contacts among 3 agents -> 34/34/33); invalid and previously imported numbers are skipped. Existing backlog is not automatically rebalanced.
5. On the agent phone start auto dial and confirm. First call starts when ready; after disconnect a saved call record removes the contact from the pending queue and starts the next-call countdown. Verify a 10-second delay, no early call, correct attempted/connected/talk-time values, and no duplicate event. Busy/no-answer attempts also leave the pending queue. The admin retains historical records.
6. Pause during countdown and choose Break, Lunch or Bio break; confirm no next call starts. End AUX and confirm a fresh countdown and recorded time. On active call use Stop auto dial after this call to avoid disconnecting the customer, then select AUX on the queue. Test incoming calls, no network, screen lock, app restart, SIM prompt and empty queue. The app does not promise background/unattended dialing; network and Android restrictions may extend the delay. Settings synchronize after calls and about every 30 seconds while visible. AUX requires server acknowledgement, and elapsed AUX continues until closed. Stats are synchronized snapshots, not payroll-grade verification.
7. In admin panel click Refresh and Export CSV; verify counts and each AUX category. Test role isolation using separate agents and check that agents only access their own pending leads and call events. Use authorized test contacts before real calling; verify telecom/DNC requirements separately.

## 7. Signed production APK and GitHub Releases

Do this only after successful tests. Keep a stable signing key for every release; losing it prevents in-place upgrades.

1. Open PowerShell. Create a secure directory outside the repository and generate a keystore using JDK 17 `keytool` (use strong unique passwords and store them safely):

```powershell
New-Item -ItemType Directory -Force "$HOME\OdiDialerSigning" | Out-Null
keytool -genkeypair -v -keystore "$HOME\OdiDialerSigning\odidialer-release.jks" -storetype JKS -alias odidialer -keyalg RSA -keysize 2048 -validity 10000
```

2. Convert the keystore bytes to base64 and copy them to clipboard, without creating a plaintext file in the repo:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("$HOME\OdiDialerSigning\odidialer-release.jks")) | Set-Clipboard
```

3. GitHub > Settings > Secrets and variables > Actions > Secrets > New repository secret. Add:

| Secret name | Value |
|---|---|
| ANDROID_KEYSTORE_BASE64 | Paste base64 clipboard content |
| ANDROID_STORE_PASSWORD | Keystore password |
| ANDROID_KEY_ALIAS | `odidialer` (or actual alias) |
| ANDROID_KEY_PASSWORD | Key password (store password if you used same) |

Clear the clipboard with `Set-Clipboard -Value ''`. Back up the keystore securely outside Git, and protect the passwords. Do not share these secrets in chat, email or Git commits. See https://developer.android.com/studio/publish/app-signing.

4. In your local project root, in the checkout printed by the publishing script, after verifying the default branch is pushed and correct, create a version tag:

```powershell
git status
git tag -a v0.2.0 -m "OdiDialer first signed release"
git push origin v0.2.0
```

The included `.github/workflows/android.yml` runs for `v*` tags, builds/lints a signed release, uploads its artifact and publishes `OdiDialer.apk` via GitHub Releases. The publish job requests contents:write for the repo token; org restrictions may still prevent publishing. Do not create a GitHub release manually first. Go to Actions and confirm both jobs green, then GitHub Releases > v0.2.0 > Assets > OdiDialer.apk. Private repo releases require authorized GitHub access, so distribute the actual APK securely to employees who lack repo access. The download URL is not public for a private repo. The debug build may use another signing key; uninstall debug before installing production if signatures differ (local state may be lost), and ensure no pending unsynced call data. Test again on production APK.

## 8. Updating the system later

Edit code locally; do not add secrets. Stage only intended source files and review `git status`/`git diff --cached` before committing:

```powershell
git add -- web android .github supabase
git commit -m "Update OdiDialer"
git push origin main
```

Netlify deploys its configured production branch automatically. Android changes require a fresh APK. Build debug via Run workflow; after testing, use a new tag (e.g. `v0.2.1`) and push that tag. Never reuse or force-update old release tags. Keep the same signing key and ensure the new build version code increases. Database changes require separate, reviewed migrations in Supabase; GitHub/Netlify do not apply SQL automatically. Back up database regularly and monitor quota/usage.

## 9. Common problems

| Symptom | Check |
|---|---|
| Git not recognized | Install Git for Windows and reopen terminal |
| Git commit identity missing | Configure `user.name` and `user.email`; retry commit |
| Git push rejected | Correct permissions, empty repository or reconcile history; no force push |
| GitHub Actions workflow not visible | `.github/workflows/android.yml` at repo root, default branch selected, Actions enabled |
| Check public configuration fails | Remove stale SUPABASE_URL/SUPABASE_KEY repository variables or ensure both match the configured project; inspect the workflow checks |
| Netlify 404 | Publish `web`, root netlify.toml, correct default branch |
| Admin login denied | Auth user confirmed, matching active `admin` profile, correct URL/key, both SQL scripts applied |
| Agent not shown | Create Auth account + `agent` profile, active=true, refresh |
| Settings/report RPC error | Ensure migration 002 applied once in the same project |
| App not installed | Android 10+, trusted source permission, signing mismatch; uninstall debug only after syncing |
| Calls not starting | Default phone role, call permission, preferred SIM, network, visible unlocked workspace, no active AUX, pending authorized leads |
| Signed release fails | Check all four Actions SECRETS and correct keystore alias/password; view job log |

Official references: https://docs.github.com/en/actions ; https://supabase.com/docs ; https://docs.netlify.com ; https://developer.android.com/develop/connectivity/telecom/dialer-app .
