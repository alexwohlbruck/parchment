import axios from 'axios'
import {
  IntegrationConfig,
  IntegrationTestResult,
  IntegrationCapabilityId,
  IntegrationId,
  Integration,
} from '../../../types/integration.types'
import { SOURCE } from '../../../constants/sources'
import { getOsmConfig } from '../../../config/osm.config'

export interface OpenStreetMapConfig extends IntegrationConfig {
  accessToken: string
  refreshToken?: string
  tokenExpiresAt?: string
  osmUserId?: number
  osmDisplayName?: string
  osmProfileImageUrl?: string
  osmAccountCreated?: string
  osmChangesetCount?: number
  osmTraceCount?: number
}

export class OpenStreetMapIntegration
  implements Integration<OpenStreetMapConfig>
{

  readonly integrationId = IntegrationId.OPENSTREETMAP_ACCOUNT
  readonly capabilityIds: IntegrationCapabilityId[] = []
  readonly capabilities = {}
  readonly sources = [SOURCE.OSM]

  protected config: OpenStreetMapConfig = {
    accessToken: '',
  }

  initialize(config: OpenStreetMapConfig): void {
    if (!this.validateConfig(config)) {
      throw new Error('Invalid configuration: access token is required')
    }
    this.config = { ...config }
  }

  async testConnection(
    config: OpenStreetMapConfig,
  ): Promise<IntegrationTestResult> {
    if (!this.validateConfig(config)) {
      return {
        success: false,
        message: 'Invalid configuration: access token is required',
      }
    }

    try {
      const response = await axios.get(`${getOsmConfig().apiBase}/user/details.json`, {
        headers: this.getAuthHeaders(config.accessToken),
      })
      const user = response.data?.user
      if (user) {
        return {
          success: true,
          message: `Connected as ${user.display_name}`,
        }
      }
      return { success: false, message: 'Unexpected response from OSM API' }
    } catch (error: any) {
      const status = error.response?.status
      if (status === 401) {
        return { success: false, message: 'Access token is invalid or expired' }
      }
      return {
        success: false,
        message: error.message || 'Failed to connect to OpenStreetMap API',
      }
    }
  }

  validateConfig(config: OpenStreetMapConfig): boolean {
    return Boolean(config && config.accessToken)
  }

  private getAuthHeaders(accessToken?: string): Record<string, string> {
    return {
      Authorization: `Bearer ${accessToken || this.config.accessToken}`,
      Accept: 'application/json',
    }
  }
}
