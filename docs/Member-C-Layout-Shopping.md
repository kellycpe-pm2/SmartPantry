# Member C layout v2 — Shopping and Notifications

Base: `557fc974e9c8ea497768b18cab5a232f1da727ec`. This patch applies directly to that commit and replaces the earlier layout ZIP; do not stack the patches.

## Boundaries

- `Screen/Shopping/`: shopping screens, editor, review and UI-only ListItem/PantryBatch state.
- `storage/ShoppingRepository.kt`: existing offline/sync coordinator.
- `storage/local/ShoppingLocalDataSource.kt`, `ShoppingCacheUpgrade.kt`, `ShoppingPhotoStorage.kt`: account preferences, atomic queue/list writes, resolved IDs, review decisions, upgrades and device image reads.
- `storage/remote/ShoppingRemoteDataSource.kt`: unchanged Supabase query/write/RPC/upload contracts.
- `storage/NotificationRepository.kt`: shared request mutex, queue replay order, update flow and NotificationBadge.
- `storage/local/NotificationLocalDataSource.kt`: snapshot/settings, timers, pending read/clear decisions, sync issue and device-alert claims, protected by the original shared local lock.
- `storage/remote/NotificationRemoteDataSource.kt`: notifications_api and before/after account checks.
- `storage/remote/CommunityRepository.kt`: existing Community sources; device image work delegates to `storage/local/CommunityImageStorage.kt`.
- `Screen/CommunityScreen/`, `Screen/Notifications/`, `Screen/Home/`: existing UI with updated packages/imports. Home includes SmartPantryApp and ContextAddButton previously located in ui/theme.
- `model/`: shared shopping/community transport and draft models, existing meal rules. Serializable identities are retained explicitly.
- `viewmodel/`: existing CommunityViewModel and DashboardViewModel.

## Behaviour preserved

Shopping preferences/keys, serialized fields, legacy backups/upgrades, request IDs, negative local IDs, atomic list/queue commits, account isolation, failure retention, retry and target-only transfer sync follow the baseline. UI bodies, quantity/purchase review rules, Community draft/draftOwner saved-state keys, edit routes, no-Caption publishing and Community recommendation sources are unchanged. Notification settings flags and preference keys, read/clear queues, timer events, shopping issue reminders, unread badge, request order and in-flight queue merge are preserved.

Teammate Create Recipe/private ingredient/Pantry/AI code changes only necessary imports or qualified references. No database, Edge Function, resource, manifest or build configuration change is included. No live SQL/RPC, GitHub push or master merge is performed during verification.

## Existing compatibility issue retained

Shopping delete still calls `shopping_list_items` with filters `id` and `user_id`, exactly as 557fc97 does. A deployed schema that does not accept that contract can still fail deletion sync. Fixing it is a separate change. Simulated deletion tests do not establish live schema compatibility.

## Validation boundary

The delivery includes clean-base application checks, Git diff checks, 22 Shopping simulated regressions, 20 Notification checks run on both baseline and split implementations, unchanged-implementation checks, a compilation of data components against real Supabase 3.6.0 JVM APIs, and an attempted `:app:assembleDebug`. The data-component compile uses a compile-only provider and Android connectivity shim, not an Android app build. Full Gradle/Compose build and live-device tests are reported separately in the delivery VALIDATION.md; do not infer that APK assembly passed from component checks.

Phone acceptance priorities: (1) offline add survives reopening, then reconnect/refresh produces one row and drains the queue; (2) transferring a Purchased shopping item produces one Pantry record. Update-install without clearing app data.
