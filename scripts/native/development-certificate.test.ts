import { expect, test } from 'bun:test'
import { leftoverCertificates } from './development-certificate'

test('leftoverCertificates takes only Development certificates the API key made', () => {
  const certificate = (id: string, certificateType: string, displayName: string) => ({ id, attributes: { certificateType, displayName } })
  const certificates = [
    certificate('ci', 'DEVELOPMENT', 'Created via API'),
    certificate('person', 'DEVELOPMENT', 'Alex Wohlbruck'),
    certificate('distribution', 'DISTRIBUTION', 'Created via API'),
  ]
  expect(leftoverCertificates(certificates).map(c => c.id)).toEqual(['ci'])
})
