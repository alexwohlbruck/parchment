import { AskToolError, type AskTool } from './ask-tool-base'

export const MAX_MEMORY_CHARS = 200

const remember: AskTool<{ fact: string }> = {
  name: 'remember',
  description:
    "Keep a lasting fact the user told you, for later conversations: where a business is, a correction to what a tool found, how they get around, what they like. One short sentence naming what it is about, e.g. \"Jyuuni, a matcha shop in Charlotte, is at 300 Camp Rd\". Never for what a tool found or for anything that holds only today.",
  parameters: {
    type: 'object',
    properties: { fact: { type: 'string', description: 'The fact, in one short sentence' } },
    required: ['fact'],
  },
  label: () => 'Remembering that',
  detail: ({ fact }) => fact,
  async run({ fact }, context) {
    const text = fact?.trim()
    if (!text) throw new AskToolError('Say what to remember.')
    if (text.length > MAX_MEMORY_CHARS) throw new AskToolError(`Keep it under ${MAX_MEMORY_CHARS} characters.`)
    context.emit({ type: 'memory', text })
    return { remembered: true }
  },
}

export const memoryTools: AskTool[] = [remember]
