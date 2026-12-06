# Release & Testing Checklist

This checklist tracks release readiness, automated verification, security checks, and manual physical-device testing required before public launch.

---

## 1. Database Migration Checklist (Supabase)

Verify all 7 migrations in `/supabase/migrations/` have been applied in order in the target Supabase project:

- [ ] `001_initial_schema.sql`
- [ ] `002_rls_policies.sql`
- [ ] `003_seed_master_problems.sql` (verify `SELECT COUNT(*) FROM public.master_problems;` returns `502`)
- [ ] `004_sync_realtime_support.sql`
- [ ] `005_backup_restore_rpc.sql`
- [ ] `006_cross_device_profile_sync.sql`
- [ ] `007_replacement_generation.sql` (verify `profiles.progress_replace_version` column exists)

---

## 2. Android Release Preparation Checklist

- [x] Application ID configured (`com.example.dsatracker`) and version set (`versionCode = 1`, `versionName = "1.0.0"`).
- [x] Minimal permissions in `AndroidManifest.xml` (`INTERNET`, `ACCESS_NETWORK_STATE` only; no broad storage permissions — SAF used for JSON backup/restore).
- [x] `android:allowBackup="false"` set in `AndroidManifest.xml` with explicit exclusions for `database`, `sharedpref`, and `file` in `backup_rules.xml` and `data_extraction_rules.xml`.
- [x] R8/ProGuard keep rules configured in `app/proguard-rules.pro` for `kotlinx.serialization`, Supabase DTOs, Room entities, and backup models.
- [x] Adaptive launcher icons present (`res/mipmap-anydpi-v26/ic_launcher.xml`, `ic_launcher_round.xml`).
- [x] Clean release strings (`about_version_value = "1.0.0"`).
- [x] No hardcoded `service_role` keys or signing passwords in source control.
- [ ] **Manual Action Required**: Supply production release signing credentials (`KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) in a secure CI/local environment when ready to build a signed release APK/AAB.
- [ ] **Manual Action Required**: Before enabling `isMinifyEnabled = true` on release builds, run full end-to-end smoke testing on a physical Android device with the minified APK.

---

## 3. Web Production & Security Checklist (Vercel)

- [x] `VITE_SUPABASE_URL` and `VITE_SUPABASE_ANON_KEY` loaded from environment variables (never hardcoded).
- [x] Browser client explicitly rejects `service_role` JWTs, `service_role` literals, and `sb_secret_*` keys (`isPrivilegedSupabaseKey`).
- [x] External problem URLs sanitized to `http://` and `https://` only (`sanitizeExternalUrl`).
- [x] Zero `dangerouslySetInnerHTML`, `innerHTML`, or `eval` usage.
- [x] SPA fallback rewrite and HTTP security headers (`HSTS`, `X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy`, `Permissions-Policy`) configured in `vercel.json` and `web/vercel.json`.
- [x] Offline IndexedDB storage privacy notice and unencrypted JSON backup notice clearly displayed.
- [x] Responsive layout verified for desktop, laptop, tablet, and mobile breakpoints; Escape key & dialog ARIA support on modals/drawers.
- [ ] **Manual Action Required**: Verify Vercel production domain is added to Supabase **Authentication → URL Configuration → Redirect URLs**.
- [ ] **Manual Action Required**: Smoke-test live Vercel URL in Chrome, Firefox, Safari, and Mobile Chrome/Safari.

---

## 4. Physical-Device & Live Backend Synchronization Test Matrix

The automated test suites verify sync logic, conflict resolution, 64-bit precision, backup compatibility, and replacement-generation handling against in-memory/fake gateways. The following **12 live multi-device scenarios** MUST be executed on real devices against your live Supabase project prior to public release:

| # | Scenario | Source → Destination | Live Device Status |
| :--- | :--- | :--- | :--- |
| 1 | Android to Web live status update (no refresh) | Android → Web | `[ ] NOT TESTED` |
| 2 | Web to Android live status update (automatic) | Web → Android | `[ ] NOT TESTED` |
| 3 | Web to Web (two browser sessions, same account) | Web A → Web B | `[ ] NOT TESTED` |
| 4 | Notes create / edit / multiline / Unicode / clear | Android ↔ Web | `[ ] NOT TESTED` |
| 5 | Revisit flag synchronization (all 4 values) | Android ↔ Web | `[ ] NOT TESTED` |
| 6 | Dashboard analytics live recalculation | Android ↔ Web | `[ ] NOT TESTED` |
| 7 | Offline Android edits → reconnect sync | Android (offline) → Cloud/Web | `[ ] NOT TESTED` |
| 8 | Offline Web edits → close/reopen browser → reconnect | Web (offline) → Cloud/Android | `[ ] NOT TESTED` |
| 9 | Simultaneous offline conflict on same problem (note preservation) | Android + Web (offline) → Cloud | `[ ] NOT TESTED` |
| 10 | Replace Restore while other device has stale offline edits | Android/Web Replace → Offline Device | `[ ] NOT TESTED` |
| 11 | Account isolation (two distinct accounts on two devices) | Account A vs Account B | `[ ] NOT TESTED` |
| 12 | Disconnected client misses events → reconnect recovery | Cloud → Reconnecting Client | `[ ] NOT TESTED` |
