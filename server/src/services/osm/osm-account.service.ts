import axios from 'axios'
import { getOsmConfig } from '../../config/osm.config'
import { APP_USER_AGENT } from '../../constants/user-agent'
import { getConfiguredIntegrations } from '../integrations/integrations.service'
import { IntegrationId } from '../../types/integration.types'

/** The user's OpenStreetMap access token, when they've connected their account. */
export async function osmAccountToken(userId: string): Promise<string | null> {
  const integrations = await getConfiguredIntegrations(userId)
  const osm = integrations.find((integration) => integration.integrationId === IntegrationId.OPENSTREETMAP_ACCOUNT)
  return (osm?.config as { accessToken?: string } | undefined)?.accessToken ?? null
}

/** Tells OpenStreetMap to forget a token, so it stops working for anyone holding a copy. */
export async function revokeOsmToken(token: string): Promise<void> {
  const { serverUrl, clientId, clientSecret } = getOsmConfig()
  const form = new URLSearchParams({ token, client_id: clientId })
  if (clientSecret) form.set('client_secret', clientSecret)
  await axios.post(`${serverUrl}/oauth2/revoke`, form.toString(), {
    headers: { 'Content-Type': 'application/x-www-form-urlencoded', 'User-Agent': APP_USER_AGENT },
  })
}

/** Posts a note as the account the token belongs to, returning OSM's GeoJSON feature for it. */
export async function postOsmNote(token: string, lat: number, lng: number, text: string) {
  const { data } = await axios.post(`${getOsmConfig().apiBase}/notes.json`, null, {
    params: { lat, lon: lng, text },
    headers: { Authorization: `Bearer ${token}`, Accept: 'application/json', 'User-Agent': APP_USER_AGENT },
  })
  return data
}

/** The text of every comment on the open notes in a bounding box, `west,south,east,north`. */
export async function openOsmNoteTexts(bbox: string): Promise<string[]> {
  const { data } = await axios.get(`${getOsmConfig().apiBase}/notes.json`, {
    params: { bbox, closed: 0 },
    headers: { Accept: 'application/json', 'User-Agent': APP_USER_AGENT },
  })
  return (data?.features ?? []).flatMap(
    (note: { properties?: { comments?: { text?: string }[] } }) => note.properties?.comments?.map((comment) => comment.text ?? '') ?? [],
  )
}
