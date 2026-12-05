import { apiErrorMessage } from '@/lib/network-errors'
import { useAppService } from '@/services/app.service'
import { useUserService } from '@/services/auth/user.service'
import { confirmTypeToDelete } from '@/components/dialogs/type-to-confirm'
import type { Role } from '@/types/auth.types'

function deleteDescription(userCount?: number): string {
  if (userCount === undefined) return 'This role will be permanently deleted and unassigned from all users.'
  if (userCount === 0) return 'This role will be permanently deleted.'
  return `This will unassign ${userCount} user${userCount === 1 ? '' : 's'} from this role and permanently delete it.`
}

export function useAdminRoleActions() {
  const appService = useAppService()
  const userService = useUserService()

  /** Resolves true once the role is gone. Pass `userCount` when it is known. */
  async function deleteRole(role: Pick<Role, 'id' | 'name'>, userCount?: number): Promise<boolean> {
    const confirmed = await confirmTypeToDelete({
      confirmValue: role.id,
      title: `Delete "${role.name}"?`,
      description: deleteDescription(userCount),
    })
    if (!confirmed) return false

    try {
      await userService.deleteRole(role.id)
      appService.toast.success('Role deleted')
      return true
    } catch (error) {
      appService.toast.error(apiErrorMessage(error, 'Failed to delete role'), { cause: error })
      return false
    }
  }

  return { deleteRole }
}
