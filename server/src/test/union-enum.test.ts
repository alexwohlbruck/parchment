import { describe, expect, test } from 'bun:test'
import { readdirSync, readFileSync } from 'node:fs'
import { join, relative } from 'node:path'
import ts from 'typescript'

const SRC = join(import.meta.dir, '..')

function sourceFiles(dir: string): string[] {
  return readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
    const path = join(dir, entry.name)
    if (entry.isDirectory()) return entry.name === 'node_modules' ? [] : sourceFiles(path)
    return entry.name.endsWith('.ts') && !entry.name.endsWith('.test.ts') ? [path] : []
  })
}

function arrayLiteral(node: ts.Node | undefined): ts.ArrayLiteralExpression | undefined {
  while (node && (ts.isAsExpression(node) || ts.isSatisfiesExpression(node) || ts.isParenthesizedExpression(node))) {
    node = node.expression
  }
  return node && ts.isArrayLiteralExpression(node) ? node : undefined
}

/** Every `t.UnionEnum(...)` whose values are a literal array, or a const declared as one, with how many values it has. */
function unionEnums(files: string[]) {
  const sizes = new Map<string, number>()
  const calls: { at: string; argument: ts.Expression }[] = []
  for (const file of files) {
    const text = readFileSync(file, 'utf8')
    if (!text.includes('UnionEnum') && !text.includes('= [')) continue
    const source = ts.createSourceFile(file, text, ts.ScriptTarget.Latest, true)
    const visit = (node: ts.Node) => {
      if (ts.isVariableDeclaration(node) && ts.isIdentifier(node.name)) {
        const array = arrayLiteral(node.initializer)
        if (array && !array.elements.some(ts.isSpreadElement)) sizes.set(node.name.text, array.elements.length)
      }
      if (
        ts.isCallExpression(node) &&
        ts.isPropertyAccessExpression(node.expression) &&
        node.expression.name.text === 'UnionEnum' &&
        node.arguments[0]
      ) {
        const line = source.getLineAndCharacterOfPosition(node.getStart()).line + 1
        calls.push({ at: `${relative(SRC, file)}:${line}`, argument: node.arguments[0] })
      }
      ts.forEachChild(node, visit)
    }
    visit(source)
  }
  return calls.map(({ at, argument }) => ({
    at,
    size: arrayLiteral(argument)?.elements.length ?? (ts.isIdentifier(argument) ? sizes.get(argument.text) : undefined),
  }))
}

const enums = unionEnums(sourceFiles(SRC))

describe('t.UnionEnum', () => {
  test('always has more than one value', () => {
    // Elysia fills a one-value UnionEnum in when the field is missing; use t.Union of t.Literal instead.
    const single = enums.filter(({ size }) => size === 1).map(({ at }) => at)
    expect(single).toEqual([])
  })

  test('finds the enums it checks', () => {
    expect(enums.filter(({ size }) => size !== undefined).length).toBeGreaterThan(3)
  })
})
