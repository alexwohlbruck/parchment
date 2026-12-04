import axios from 'axios'
import { getOsmConfig } from '../../config/osm.config'

const JSON_HEADERS = { Accept: 'application/json' }

function asAccount(accessToken: string) {
  return {
    Authorization: `Bearer ${accessToken}`,
    Accept: 'application/json',
  }
}

/** Raw note features in a bounding box, `west,south,east,north`. */
export async function fetchOsmNotes(bbox: string, limit: number, closed: number): Promise<any[]> {
  const response = await axios.get(`${getOsmConfig().apiBase}/notes.json`, {
    params: { bbox, limit, closed },
    headers: JSON_HEADERS,
  })
  return response.data?.features || []
}

export async function fetchOsmNote(id: string) {
  const response = await axios.get(`${getOsmConfig().apiBase}/notes/${id}.json`, {
    headers: JSON_HEADERS,
  })
  return response.data
}

export async function commentOnOsmNote(accessToken: string, id: string, text: string) {
  const response = await axios.post(`${getOsmConfig().apiBase}/notes/${id}/comment.json`, null, {
    params: { text },
    headers: asAccount(accessToken),
  })
  return response.data
}

export async function setOsmNoteStatus(
  accessToken: string,
  id: string,
  action: 'close' | 'reopen',
  text?: string,
) {
  const response = await axios.post(`${getOsmConfig().apiBase}/notes/${id}/${action}.json`, null, {
    params: text ? { text } : undefined,
    headers: asAccount(accessToken),
  })
  return response.data
}
