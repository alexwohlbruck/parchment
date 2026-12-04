import type {
  AuthenticationResponseJSON,
  PublicKeyCredentialRequestOptionsJSON,
} from '@simplewebauthn/types'

export type StepUpChallenge =
  | { method: 'passkey'; options: PublicKeyCredentialRequestOptionsJSON }
  | { method: 'email' }

export interface StepUpProof {
  passkey?: AuthenticationResponseJSON
  code?: string
}
