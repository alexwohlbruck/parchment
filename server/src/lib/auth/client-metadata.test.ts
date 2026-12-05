import { describe, expect, test } from 'bun:test'
import { isClientMetadataUrl, parseClientMetadata } from './client-metadata'

const clientId = 'https://claude.ai/oauth/mcp-oauth-client-metadata'
const valid = {
  client_id: clientId,
  client_name: 'Claude',
  client_uri: 'https://claude.ai',
  redirect_uris: ['https://claude.ai/api/mcp/auth_callback'],
  token_endpoint_auth_method: 'none',
}

describe('isClientMetadataUrl', () => {
  test('accepts an HTTPS URL with a path', () => {
    expect(isClientMetadataUrl(clientId)).toBe(true)
    expect(isClientMetadataUrl('https://app.example.com/client.json?v=2')).toBe(true)
  })

  test('rejects registered ids, plain HTTP, bare origins, credentials, fragments and dot segments', () => {
    expect(isClientMetadataUrl('k3j4h5g6')).toBe(false)
    expect(isClientMetadataUrl('http://claude.ai/client.json')).toBe(false)
    expect(isClientMetadataUrl('https://claude.ai')).toBe(false)
    expect(isClientMetadataUrl('https://claude.ai/')).toBe(false)
    expect(isClientMetadataUrl('https://user:pw@claude.ai/client.json')).toBe(false)
    expect(isClientMetadataUrl('https://claude.ai/client.json#x')).toBe(false)
    expect(isClientMetadataUrl('https://claude.ai/client.json#')).toBe(false)
    expect(isClientMetadataUrl('https://claude.ai/a/../client.json')).toBe(false)
    expect(isClientMetadataUrl('https://claude.ai/./client.json')).toBe(false)
  })
})

describe('parseClientMetadata', () => {
  test('reads the name, redirect URIs and a same-host client URI', () => {
    expect(parseClientMetadata(clientId, valid)).toEqual({
      name: 'Claude',
      redirectUris: ['https://claude.ai/api/mcp/auth_callback'],
      clientUri: 'https://claude.ai',
    })
  })

  test('falls back to the host for a missing name and drops a client URI on another host', () => {
    const { client_name, ...unnamed } = valid
    expect(parseClientMetadata(clientId, { ...unnamed, client_uri: 'https://evil.example' })).toEqual({
      name: 'claude.ai',
      redirectUris: valid.redirect_uris,
      clientUri: undefined,
    })
  })

  test('refuses a document for another client_id', () => {
    expect(() => parseClientMetadata(clientId, { ...valid, client_id: 'https://claude.ai/other' })).toThrow('client_id')
  })

  test('refuses confidential clients', () => {
    expect(() => parseClientMetadata(clientId, { ...valid, client_secret: 'x' })).toThrow('secret')
    expect(() => parseClientMetadata(clientId, { ...valid, token_endpoint_auth_method: 'client_secret_post' })).toThrow(
      'public',
    )
  })

  test('refuses missing or disallowed redirect URIs', () => {
    expect(() => parseClientMetadata(clientId, { ...valid, redirect_uris: [] })).toThrow('redirect_uris')
    expect(() => parseClientMetadata(clientId, { ...valid, redirect_uris: ['http://evil.example/cb'] })).toThrow(
      'redirect_uris',
    )
    expect(() => parseClientMetadata(clientId, [valid])).toThrow('JSON object')
  })
})
