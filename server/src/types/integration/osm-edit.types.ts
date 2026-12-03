export interface OsmNote {
  id: number
  lat: number
  lng: number
  status: 'open' | 'closed'
  comments: OsmNoteComment[]
  createdAt: string
  closedAt?: string
}

export interface OsmNoteComment {
  date: string
  uid?: number
  user?: string
  action: 'opened' | 'commented' | 'closed' | 'reopened'
  text: string
}

export interface OsmMapEditCapability {
  createNote(lat: number, lng: number, text: string): Promise<OsmNote>
  getNote(id: number): Promise<OsmNote>
  commentOnNote(id: number, text: string): Promise<OsmNote>
  closeNote(id: number, text?: string): Promise<OsmNote>
  createChangeset(tags: Record<string, string>): Promise<number>
  uploadChange(changesetId: number, osmChange: string): Promise<void>
  closeChangeset(changesetId: number): Promise<void>
}
