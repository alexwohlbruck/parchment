import { api } from '@/lib/api'
import type { ContentReport, ReportReason, ReportStatus, UserBlock } from '@/types/moderation.types'
import type { ReportTarget } from '@/lib/moderation/report-target'
import type { Serialized } from '@server/types/wire.types'

export async function sendReport(target: ReportTarget, reason: ReportReason, details?: string) {
  const { authorName: _, ...report } = target
  await api.post('/moderation/reports', { ...report, reason, details: details?.trim() || undefined })
}

export async function fetchBlocks(): Promise<{ blocks: Serialized<UserBlock>[]; reported: string[] }> {
  const { data } = await api.get<{ blocks: Serialized<UserBlock>[]; reported?: string[] }>('/moderation/blocks')
  return { blocks: data.blocks, reported: data.reported ?? [] }
}

export async function createBlock(authorKey: string, label: string): Promise<Serialized<UserBlock>> {
  return (await api.post<{ block: Serialized<UserBlock> }>('/moderation/blocks', { authorKey, label })).data.block
}

export async function deleteBlock(id: string): Promise<void> {
  await api.delete(`/moderation/blocks/${id}`)
}

export async function fetchReports(status?: ReportStatus, page = 1) {
  const { data } = await api.get<{ data: Serialized<ContentReport>[]; total: number; page: number; limit: number }>(
    '/moderation/reports',
    { params: { status, page } },
  )
  return data
}

export async function updateReportStatus(id: string, status: ReportStatus): Promise<void> {
  await api.patch(`/moderation/reports/${id}`, { status })
}
