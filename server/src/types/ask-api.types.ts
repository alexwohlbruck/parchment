import { t } from 'elysia'
import { ASK_SKILLS } from './ask.types'

// A one-member UnionEnum is a constant, which Elysia fills in when the field is missing.
export const AskSkillSchema = t.Union(
  ASK_SKILLS.map((skill) => t.Literal(skill)),
  {
    description: 'A task the app starts, e.g. "find-on-web". The question is then its subject, such as a business name, and the server writes the prompt.',
  },
)
