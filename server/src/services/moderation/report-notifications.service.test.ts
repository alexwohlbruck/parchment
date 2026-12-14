import { beforeEach, describe, expect, mock, test } from 'bun:test'

let admins: string[] = []
const sendMail = mock(async (_options: unknown) => undefined)
const error = mock((..._args: unknown[]) => undefined)

mock.module('../user/role.service', () => ({ listAdminEmails: async () => admins }))
mock.module('../email/mailer.service', () => ({ sendMail }))
mock.module('../../config/origins.config', () => ({ clientOrigin: 'https://map.parchment.test' }))
mock.module('../../lib/logger', () => ({ logger: { info() {}, warn() {}, debug() {}, error } }))

const { notifyAdminsOfReport } = await import('./report-notifications.service')

beforeEach(() => {
  sendMail.mockReset()
  error.mockClear()
})

describe('notifyAdminsOfReport', () => {
  test('sends one email to every admin, linking to Reports', async () => {
    admins = ['a@parchment.test', 'b@parchment.test']
    await notifyAdminsOfReport({ contentType: 'review', reason: 'spam' })

    expect(sendMail).toHaveBeenCalledTimes(1)
    expect(sendMail.mock.calls[0][0]).toEqual({
      to: ['a@parchment.test', 'b@parchment.test'],
      template: 'content-report',
      data: { summary: 'review · spam', reportsUrl: 'https://map.parchment.test/settings/reports' },
    })
  })

  test('sends nothing when the server has no admins', async () => {
    admins = []
    await notifyAdminsOfReport({ contentType: 'note', reason: 'offensive' })
    expect(sendMail).not.toHaveBeenCalled()
  })

  test('logs a failed send instead of failing the report', async () => {
    admins = ['a@parchment.test']
    sendMail.mockImplementationOnce(async () => {
      throw new Error('SMTP down')
    })
    await notifyAdminsOfReport({ contentType: 'user', reason: 'harassment' })
    expect(error).toHaveBeenCalledTimes(1)
  })
})
