import type {
  AccessTokenSummary as ServerAccessTokenSummary,
  CreatedAccessToken as ServerCreatedAccessToken,
} from '@server/types/access-token.types'
import type { Serialized } from '@server/types/wire.types'

export {
  TOKEN_SCOPES,
  PERSONAL_TOKEN_DAYS,
  type TokenScope,
  type AccessTokenKind,
  type PersonalTokenLifetime,
  type AuthorizationRequestDetails,
} from '@server/types/access-token.types'

export type AccessTokenSummary = Serialized<ServerAccessTokenSummary>
export type CreatedAccessToken = Serialized<ServerCreatedAccessToken>
