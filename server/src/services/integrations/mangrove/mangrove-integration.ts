import axios from 'axios'
import type {
  Integration,
  IntegrationConfig,
  IntegrationTestResult,
  ReviewsCapability,
} from '../../../types/integration.types'
import {
  IntegrationCapabilityId,
  IntegrationId,
} from '../../../types/integration.types'
import { SOURCE } from '../../../constants/sources'
import { APP_USER_AGENT } from '../../../constants/user-agent'

const API_URL = 'https://api.mangrove.reviews'

export interface MangroveConfig extends IntegrationConfig {
  /** Client id registered with Mangrove's signer; enables writing reviews. */
  signerClientId?: string
}

/**
 * Open, signed place reviews from mangrove.reviews. Keyless. Reviews reach
 * places through barrelman's import of Mangrove's dump; this integration lets
 * people write them.
 */
export class MangroveIntegration implements Integration<MangroveConfig> {
  readonly integrationId = IntegrationId.MANGROVE
  readonly capabilityIds = [IntegrationCapabilityId.REVIEWS]
  readonly capabilities = { reviews: {} as ReviewsCapability }
  readonly sources = [SOURCE.MANGROVE]

  initialize(_config: MangroveConfig): void {}

  validateConfig(_config: MangroveConfig): boolean {
    return true
  }

  async testConnection(
    _config: MangroveConfig,
  ): Promise<IntegrationTestResult> {
    try {
      await axios.get(`${API_URL}/reviews`, {
        params: { limit: 1 },
        headers: { 'User-Agent': APP_USER_AGENT },
        timeout: 8000,
      })
      return { success: true }
    } catch (error: any) {
      return {
        success: false,
        message: error?.message || 'Failed to connect to Mangrove',
      }
    }
  }
}
