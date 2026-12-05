import { describe, test, expect, mock, beforeEach } from 'bun:test'
import { authMockModule, resetAuth, setAuthUser, TEST_USER } from '../../test/auth-mock'
import { createDbMock } from '../../test/db-mock'
import { createTestApp, req } from '../../test/app'

const dbMock = createDbMock()
mock.module('../../db', () => ({ db: dbMock.db }))
mock.module('../../config', () => ({
  origins: {
    clientOrigin: 'https://app.parchment.test',
    serverOrigin: 'https://api.parchment.test',
  },
}))
mock.module('../../lib/id', () => ({ generateId: () => 'generated-id' }))

const issued = {
  accessToken: 'oat_access',
  refreshToken: 'ort_refresh',
  expiresIn: 3600,
  scopes: ['library:read'],
}
const issueOAuthTokens = mock(async (..._args: unknown[]) => issued)
const refreshOAuthTokens = mock(
  async (_token: string, _clientId: string) => issued as typeof issued | null,
)
const revokeOAuthSecret = mock(async (_token: string, _clientId: string) => undefined)
mock.module('../../services/auth/access-token.service', () => ({
  issueOAuthTokens,
  refreshOAuthTokens,
  revokeOAuthSecret,
  isScopedTokenSecret: () => false,
  tokenRateProfile: async () => null,
}))
mock.module('../../middleware/auth.middleware', () => authMockModule())
const clientFromMetadataUrl = mock(async (_clientId: string) => null as unknown)
mock.module('../../services/auth/client-metadata.service', () => ({ clientFromMetadataUrl }))

const oauth = (await import('./oauth.controller')).default
const app = createTestApp(oauth)

const client = {
  id: 'client-1',
  name: 'Desk app',
  redirectUris: ['https://desk.test/callback'],
  clientUri: null,
  createdAt: new Date('2026-01-01T00:00:00Z'),
}
const authorization = {
  client_id: 'client-1',
  redirect_uri: 'https://desk.test/callback',
  response_type: 'code',
  code_challenge: 'E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM',
  code_challenge_method: 'S256',
  state: 'xyz',
}
let ip = 0
const fresh = () => ({ 'x-forwarded-for': `10.0.0.${++ip}` })

beforeEach(() => {
  resetAuth()
  dbMock.reset()
  issueOAuthTokens.mockClear()
  refreshOAuthTokens.mockClear()
  refreshOAuthTokens.mockImplementation(async () => issued)
  revokeOAuthSecret.mockClear()
  clientFromMetadataUrl.mockReset()
  clientFromMetadataUrl.mockImplementation(async () => null)
})

describe('GET /.well-known/oauth-authorization-server', () => {
  test('advertises both dynamic registration and client metadata documents', async () => {
    const res = await req(app).get('/.well-known/oauth-authorization-server')

    expect(res.body.registration_endpoint).toBe('https://api.parchment.test/oauth/register')
    expect(res.body.client_id_metadata_document_supported).toBe(true)
  })
})

describe('POST /oauth/token', () => {
  const token = (body: Record<string, string>) =>
    req(app).post('/oauth/token', { body, headers: fresh() })

  test('needs a client_id', async () => {
    const res = await token({ grant_type: 'refresh_token' })

    expect(res.status).toBe(400)
    expect(res.body).toEqual({
      error: 'invalid_request',
      error_description: 'client_id is required',
    })
    expect(res.headers.get('cache-control')).toBe('no-store')
  })

  test('401s for an unknown client', async () => {
    dbMock.queueSelect([])

    const res = await token({ grant_type: 'refresh_token', client_id: 'ghost' })

    expect(res.status).toBe(401)
    expect(res.body.error).toBe('invalid_client')
  })

  test('refuses a token meant for another server', async () => {
    dbMock.queueSelect([client])

    const res = await token({
      grant_type: 'refresh_token',
      client_id: 'client-1',
      resource: 'https://elsewhere.test',
    })

    expect(res.status).toBe(400)
    expect(res.body.error).toBe('invalid_target')
    expect(refreshOAuthTokens).not.toHaveBeenCalled()
  })

  test('refuses a grant type it does not support', async () => {
    dbMock.queueSelect([client])

    const res = await token({ grant_type: 'password', client_id: 'client-1' })

    expect(res.status).toBe(400)
    expect(res.body).toEqual({
      error: 'unsupported_grant_type',
      error_description: 'Use authorization_code or refresh_token',
    })
  })

  test('names the field an authorization_code exchange is missing', async () => {
    dbMock.queueSelect([client])

    const res = await token({ grant_type: 'authorization_code', client_id: 'client-1' })

    expect(res.body).toEqual({
      error: 'invalid_request',
      error_description: 'code is required',
    })
  })

  test('an unknown authorization code is an invalid grant', async () => {
    dbMock.queueSelect([client])
    dbMock.queueReturning([])

    const res = await token({
      grant_type: 'authorization_code',
      client_id: 'client-1',
      code: 'nope',
      redirect_uri: 'https://desk.test/callback',
      code_verifier: 'v',
    })

    expect(res.status).toBe(400)
    expect(res.body.error).toBe('invalid_grant')
    expect(issueOAuthTokens).not.toHaveBeenCalled()
  })

  test('refreshes tokens for the client that holds them', async () => {
    dbMock.queueSelect([client])

    const res = await token({
      grant_type: 'refresh_token',
      client_id: 'client-1',
      refresh_token: 'ort_old',
      resource: 'https://api.parchment.test/mcp/',
    })

    expect(res.status).toBe(200)
    expect(res.body).toEqual({
      access_token: 'oat_access',
      token_type: 'Bearer',
      expires_in: 3600,
      refresh_token: 'ort_refresh',
      scope: 'library:read',
    })
    expect(res.headers.get('cache-control')).toBe('no-store')
    expect(res.headers.get('pragma')).toBe('no-cache')
    expect(refreshOAuthTokens).toHaveBeenCalledWith('ort_old', 'client-1')
  })

  test('a dead refresh token is an invalid grant', async () => {
    dbMock.queueSelect([client])
    refreshOAuthTokens.mockImplementation(async () => null)

    const res = await token({
      grant_type: 'refresh_token',
      client_id: 'client-1',
      refresh_token: 'ort_dead',
    })

    expect(res.status).toBe(400)
    expect(res.body).toEqual({
      error: 'invalid_grant',
      error_description: 'The refresh token is invalid or expired',
    })
  })
})

describe('POST /oauth/revoke', () => {
  test('revokes when given a token and its client', async () => {
    const res = await req(app).post('/oauth/revoke', {
      body: { token: 'oat_x', client_id: 'client-1' },
    })

    expect(res.status).toBe(200)
    expect(revokeOAuthSecret).toHaveBeenCalledWith('oat_x', 'client-1')
  })

  test('answers 200 and does nothing without a client', async () => {
    const res = await req(app).post('/oauth/revoke', { body: { token: 'oat_x' } })

    expect(res.status).toBe(200)
    expect(revokeOAuthSecret).not.toHaveBeenCalled()
  })
})

describe('POST /oauth/register', () => {
  test('registers a public client', async () => {
    dbMock.queueReturning([client])

    const res = await req(app).post('/oauth/register', {
      body: { redirect_uris: ['https://desk.test/callback'], client_name: 'Desk app' },
      headers: fresh(),
    })

    expect(res.status).toBe(201)
    expect(res.body).toEqual({
      client_id: 'client-1',
      client_id_issued_at: 1767225600,
      client_name: 'Desk app',
      redirect_uris: ['https://desk.test/callback'],
      grant_types: ['authorization_code', 'refresh_token'],
      response_types: ['code'],
      token_endpoint_auth_method: 'none',
    })
    expect(res.headers.get('cache-control')).toBe('no-store')
  })

  test('refuses a registration without redirect URIs', async () => {
    const res = await req(app).post('/oauth/register', { body: {}, headers: fresh() })

    expect(res.status).toBe(400)
    expect(res.body.error).toBe('invalid_redirect_uri')
    expect(dbMock.insertCount).toBe(0)
  })
})

describe('authorization', () => {
  test('a valid request is sent on to the consent screen with its query intact', async () => {
    dbMock.queueSelect([client])

    const res = await req(app).get('/oauth/authorize', { query: authorization })

    expect(res.status).toBe(302)
    const location = new URL(res.headers.get('location')!)
    expect(location.origin + location.pathname).toBe('https://app.parchment.test/oauth/authorize')
    expect(location.searchParams.get('client_id')).toBe('client-1')
    expect(location.searchParams.get('state')).toBe('xyz')
  })

  test('an unregistered redirect URI is answered here, never redirected to', async () => {
    dbMock.queueSelect([client])

    const res = await req(app).get('/oauth/authorize', {
      query: { ...authorization, redirect_uri: 'https://evil.test/cb' },
    })

    expect(res.status).toBe(400)
    expect(res.body.error).toBe('invalid_request')
  })

  test('any other problem is reported to the redirect URI', async () => {
    dbMock.queueSelect([client])

    const res = await req(app).get('/oauth/authorize', {
      query: { ...authorization, response_type: 'token' },
    })

    expect(res.status).toBe(302)
    const location = new URL(res.headers.get('location')!)
    expect(location.origin).toBe('https://desk.test')
    expect(location.searchParams.get('error')).toBe('unsupported_response_type')
    expect(location.searchParams.get('state')).toBe('xyz')
  })

  test('the consent screen gets the client, every scope by default, and a decline link', async () => {
    dbMock.queueSelect([client])

    const res = await req(app).get('/oauth/authorize/request', { query: authorization })

    expect(res.status).toBe(200)
    expect(res.body.client).toEqual({ id: 'client-1', name: 'Desk app', redirectHost: 'desk.test' })
    expect(res.body.scopes.length).toBeGreaterThan(1)
    const deny = new URL(res.body.denyUrl)
    expect(deny.searchParams.get('error')).toBe('access_denied')
    expect(deny.searchParams.get('state')).toBe('xyz')
    expect(deny.searchParams.get('iss')).toBe('https://api.parchment.test')
  })

  test('a client identified by a metadata document is looked up there and shown with its host', async () => {
    const clientId = 'https://desk.test/oauth/client.json'
    clientFromMetadataUrl.mockImplementation(async () => ({ ...client, id: clientId }))

    const res = await req(app).get('/oauth/authorize/request', {
      query: { ...authorization, client_id: clientId },
    })

    expect(res.status).toBe(200)
    expect(clientFromMetadataUrl).toHaveBeenCalledWith(clientId)
    expect(dbMock.selectCount).toBe(0)
    expect(res.body.client).toEqual({
      id: clientId,
      name: 'Desk app',
      redirectHost: 'desk.test',
      verifiedHost: 'desk.test',
    })
  })

  test('a metadata document that cannot be used is an unknown client', async () => {
    const res = await req(app).get('/oauth/authorize', {
      query: { ...authorization, client_id: 'https://desk.test/oauth/client.json' },
    })

    expect(res.status).toBe(400)
    expect(res.body.error).toBe('invalid_client')
  })

  test('the consent screen learns where to send a redirectable error', async () => {
    dbMock.queueSelect([client])

    const res = await req(app).get('/oauth/authorize/request', {
      query: { ...authorization, response_type: 'token' },
    })

    expect(res.status).toBe(400)
    expect(res.body.error).toBe('unsupported_response_type')
    expect(res.body.redirectTo).toContain('https://desk.test/callback?')
  })

  test('approving stores a single-use code for the caller and returns the redirect', async () => {
    dbMock.queueSelect([client])

    const res = await req(app).post('/oauth/authorize', {
      body: { ...authorization, scope: 'library:read' },
    })

    expect(res.status).toBe(200)
    const redirect = new URL(res.body.redirectTo)
    expect(redirect.origin + redirect.pathname).toBe('https://desk.test/callback')
    expect(redirect.searchParams.get('code')).toBeTruthy()
    expect(redirect.searchParams.get('state')).toBe('xyz')
    expect(dbMock.inserted[0]).toMatchObject({
      clientId: 'client-1',
      userId: TEST_USER.id,
      redirectUri: 'https://desk.test/callback',
      codeChallenge: authorization.code_challenge,
      scopes: ['library:read'],
    })
  })

  test('approving nothing is refused before the request is looked up', async () => {
    const res = await req(app).post('/oauth/authorize', {
      body: { ...authorization, scope: 'made-up' },
    })

    expect(res.status).toBe(400)
    expect(res.body.error).toBe('invalid_scope')
    expect(dbMock.selectCount).toBe(0)
  })

  test('approving a redirectable error returns the error redirect', async () => {
    dbMock.queueSelect([client])

    const res = await req(app).post('/oauth/authorize', {
      body: { ...authorization, response_type: 'token', scope: 'library:read' },
    })

    expect(res.status).toBe(200)
    expect(res.body.redirectTo).toContain('error=unsupported_response_type')
    expect(dbMock.insertCount).toBe(0)
  })

  test('the consent routes need a session; starting authorization does not', async () => {
    setAuthUser(null)
    dbMock.queueSelect([client])

    expect((await req(app).get('/oauth/authorize/request', { query: authorization })).status).toBe(401)
    expect((await req(app).post('/oauth/authorize', { body: authorization })).status).toBe(401)
    expect((await req(app).get('/oauth/authorize', { query: authorization })).status).toBe(302)
  })
})
