import type { Permission, PermissionRule } from '../../types/auth.types'

export function hasPermission(
  userPermissions: Permission['id'][],
  rule: PermissionRule,
) {
  if (typeof rule === 'string') {
    return hasAllPermissions(userPermissions, rule)
  } else {
    if (rule.all && hasAllPermissions(userPermissions, rule.all)) {
      return true
    }
    if (rule.any && hasAnyPermission(userPermissions, rule.any)) {
      return true
    }
    return false
  }
}

/**
 * Check user has all permissions required. Can pass a single permission ID or a list
 */
function hasAllPermissions(
  userPermissions: Permission['id'][],
  requiredPermissions: Permission['id'] | Permission['id'][],
) {
  const hasPermission = Array.isArray(requiredPermissions)
    ? requiredPermissions.every((permission) =>
        userPermissions.includes(permission),
      )
    : userPermissions.includes(requiredPermissions)

  return hasPermission
}

/**
 * Check if a user has any of a given list of permission IDs
 */
function hasAnyPermission(
  userPermissions: Permission['id'][],
  requiredPermissions: Permission['id'][],
) {
  return requiredPermissions.some((value) => userPermissions.includes(value))
}
