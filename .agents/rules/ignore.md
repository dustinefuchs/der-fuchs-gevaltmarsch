---
trigger: always_on
description: Skip Gradle/Xcode caches, build bloat, and signing files
---
Do not read, search, or edit these paths during normal work:
- **/build/
- .gradle/
- .kotlin/
- .idea/caches/, .idea/modules/, .idea/workspace.xml, .idea/deviceManager.xml, .idea/deploymentTargetSelector.xml
- local.properties
- *.jks, *.keystore, *.p12, *.mobileprovision
- iosApp/**/DerivedData/, iosApp/**/xcuserdata/, iosApp/**/*.xcarchive, iosApp/Pods/
- .DS_Store, **/.DS_Store

Debug exception: When diagnosing a build, compile, or test failure, you may read specific targeted files under `**/build/reports/`, `**/build/test-results/`, or `**/build/generated/` (never scan all of `build/`).

Never access `local.properties`, keystores, or provisioning profiles.
Keep reading normal source and config: app/src/, wear/src/, core/src/, iosApp/, docs/, shared/design-tokens.json, gradle/libs.versions.toml, .github/workflows/, and AGENTS.md.
