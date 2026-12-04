import { IntegrationManagerService } from './core/integration-manager.service'

// Create a singleton instance of the IntegrationManagerService
export const integrationManager = new IntegrationManagerService()

// Re-export types and interfaces
export * from './core/integration-manager.service'
export * from './core/integration-registry'
export * from '../../types/integration.types'
