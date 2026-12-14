#!/usr/bin/env bash
# Xcode post-build step: remove the CarPlay scenes from the built Info.plist unless PARCHMENT_CARPLAY is YES, so a
# device build doesn't offer CarPlay before Apple grants the navigation entitlement (14h).
set -euo pipefail

[[ "${PARCHMENT_CARPLAY:-NO}" == YES ]] && exit 0

plist="$TARGET_BUILD_DIR/$INFOPLIST_PATH"
buddy=/usr/libexec/PlistBuddy
manifest=:UIApplicationSceneManifest

delete() { "$buddy" -c "Delete $1" "$plist" 2>/dev/null || true; }

delete "$manifest:CPSupportsInstrumentClusterNavigationScene"
delete "$manifest:CPSupportsDashboardNavigationScene"
for role in CPTemplateApplicationSceneSessionRoleApplication \
  CPTemplateApplicationInstrumentClusterSceneSessionRoleApplication \
  CPTemplateApplicationDashboardSceneSessionRoleApplication; do
  delete "$manifest:UISceneConfigurations:$role"
done
if [[ "$("$buddy" -c "Print $manifest:UISceneConfigurations" "$plist" 2>/dev/null | tr -d '[:space:]')" == "Dict{}" ]]; then
  delete "$manifest:UISceneConfigurations"
fi
