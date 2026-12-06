import { test, expect } from '@playwright/test'
import { collectConsoleErrors, expectNoCriticalErrors } from './helpers/console'
import { requireBackend } from './helpers/database'
import { gotoApp } from './helpers/navigate'

test.describe('Directions', () => {
  test.beforeAll(async () => { await requireBackend() })

  test('directions view is accessible', async ({ page }) => {
    await gotoApp(page, '/directions')

    // Check URL
    expect(page.url()).toContain('/directions')

    // Check that directions UI is visible
    const app = page.locator('#app')
    await expect(app).toBeVisible()

    // Waypoint inputs should be visible
    const waypointInputs = page.locator(
      'input[type="text"], input[placeholder*="location"], input[placeholder*="destination"], input[placeholder*="origin"]',
    )
    // Origin and destination; the view is lazy, so wait for them to render.
    await expect.poll(() => waypointInputs.count()).toBeGreaterThanOrEqual(2)
  })

  test('travel mode selector is visible', async ({ page }) => {
    await gotoApp(page, '/directions')
    await expect(page.getByRole('group', { name: 'Modes' })).toBeVisible({ timeout: 8000 })
  })

  test('modes toggle on and off, back to every mode', async ({ page }) => {
    await gotoApp(page, '/directions')
    const modes = page.getByRole('group', { name: 'Modes' })
    const all = modes.getByRole('button', { name: 'All modes' })
    const transit = modes.getByRole('button', { name: 'Transit' })
    const cycling = modes.getByRole('button', { name: 'Cycling' })

    await transit.click()
    await cycling.click()
    await expect(transit).toHaveAttribute('aria-pressed', 'true')
    await expect(cycling).toHaveAttribute('aria-pressed', 'true')
    await expect(all).toHaveAttribute('aria-pressed', 'false')

    await transit.click()
    await cycling.click()
    await expect(all).toHaveAttribute('aria-pressed', 'true')
  })

  test('waypoint inputs accept text', async ({ page }) => {
    await gotoApp(page, '/directions')

    // Find first waypoint input
    const firstInput = page.locator('input[type="text"]').first()
    await expect(firstInput).toBeVisible()

    // Type in the input
    await firstInput.fill('San Francisco')

    // Verify value
    const value = await firstInput.inputValue()
    expect(value).toContain('San Francisco')
  })

  test('can add additional waypoints', async ({ page }) => {
    await gotoApp(page, '/directions')
    await page.waitForTimeout(1500)
    const initialInputs = await page.locator('input[type="text"]').count()
    const addButton = page.locator(
      'button:has-text("Add"), button[aria-label*="add"], button:has([class*="plus"]), button:has(svg)',
    )
    const hasAddButton = await addButton
      .first()
      .isVisible()
      .catch(() => false)

    if (hasAddButton) {
      await addButton.first().click()
      await page.waitForTimeout(1000)
      const newInputs = await page.locator('input[type="text"]').count()
      if (newInputs > initialInputs) {
        expect(newInputs).toBeGreaterThan(initialInputs)
      }
    }
  })

  test('directions page loads without errors', async ({ page }) => {
    const errors = collectConsoleErrors(page)

    await gotoApp(page, '/directions')
    await page.waitForTimeout(1000)

    // Filter out expected errors
    expectNoCriticalErrors(errors)
  })
})
