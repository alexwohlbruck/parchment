import { clientOrigin } from '../../config/origins.config'
import { logger } from '../../lib/logger'
import { sendMail } from '../email/mailer.service'
import { listAdminEmails } from '../user/role.service'
import type { ReportContentType, ReportReason } from '../../types/moderation.types'

/** One email to every admin per report, so a lone moderator hears about it without polling. */
export async function notifyAdminsOfReport(report: { contentType: ReportContentType; reason: ReportReason }) {
  try {
    const admins = await listAdminEmails()
    if (!admins.length) return
    await sendMail({
      to: admins,
      template: 'content-report',
      data: {
        summary: `${report.contentType} · ${report.reason}`,
        reportsUrl: `${clientOrigin}/settings/reports`,
      },
    })
  } catch (error) {
    logger.error({ err: error }, 'Could not email admins about a report')
  }
}
