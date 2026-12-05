import { useRouter } from 'vue-router'
import { AppRoute } from '@/router/app-route'
import { apiErrorMessage } from '@/lib/network-errors'
import { fullName } from '@/lib/identity/display-name'
import { useAppService } from '@/services/app.service'
import { useAuthService } from '@/services/auth/auth.service'
import { useUserService } from '@/services/auth/user.service'
import { confirmTypeToDelete } from '@/components/dialogs/type-to-confirm'
import type { User } from '@/types/auth.types'

type NamedUser = Pick<User, 'id' | 'firstName' | 'lastName'>

export function useAdminUserActions() {
  const router = useRouter()
  const appService = useAppService()
  const authService = useAuthService()
  const userService = useUserService()

  const nameOf = (user: NamedUser) => fullName(user) || 'this user'

  async function impersonate(user: NamedUser) {
    const confirmed = await appService.confirm({
      title: `Impersonate ${nameOf(user)}?`,
      description:
        'You will be logged in as this user. A banner will appear at the bottom of the screen to return to your admin session.',
    })
    if (!confirmed) return

    try {
      await authService.impersonateUser(user.id)
      router.push({ name: AppRoute.MAP })
    } catch (error) {
      appService.toast.error(apiErrorMessage(error, 'Failed to impersonate user'), { cause: error })
    }
  }

  /** Resolves true once the user is gone. */
  async function deleteUser(user: NamedUser): Promise<boolean> {
    const confirmed = await confirmTypeToDelete({
      confirmValue: 'delete-user',
      title: `Delete ${nameOf(user)}?`,
      description: 'This will permanently remove the user and invalidate all their sessions.',
    })
    if (!confirmed) return false

    try {
      await userService.deleteUser(user.id)
      appService.toast.success('User deleted')
      return true
    } catch (error) {
      appService.toast.error(apiErrorMessage(error, 'Failed to delete user'), { cause: error })
      return false
    }
  }

  return { impersonate, deleteUser }
}
