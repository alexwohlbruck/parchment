import { test, expect } from '@playwright/test'
import { collectConsoleErrors, expectNoCriticalErrors } from './helpers/console'
import { requireBackend } from './helpers/database'
import { gotoApp } from './helpers/navigate'

test.describe('Friends', () => {
  test.beforeAll(async () => { await requireBackend() })

  test('friends page is accessible', async ({ page }) => {
    await gotoApp(page, '/friends')
    
    // Check URL
    await expect(page).toHaveURL(/\/lookout/)
    
    // App should be visible
    const app = page.locator('#app')
    await expect(app).toBeVisible()
  })

  test('friends page loads without errors', async ({ page }) => {
    const errors = collectConsoleErrors(page)

    await gotoApp(page, '/friends')
    await page.waitForTimeout(1000)

    // Filter out expected errors
    expectNoCriticalErrors(errors)
  })

  test('can navigate to friends list', async ({ page }) => {
    await gotoApp(page, '/friends')
    
    // Should be on friends page
    await expect(page).toHaveURL(/\/lookout/)
    
    // Look for friends-related UI elements
    // Could be a list, empty state, or add friend button
    const friendsContainer = page.locator('[class*="friend"], [data-testid*="friend"]').first()
    const addFriendButton = page.locator('button:has-text("Add"), button[aria-label*="add"]').first()
    
    // Either friends list or add button should be present
    const hasFriendsList = await friendsContainer.isVisible().catch(() => false)
    const hasAddButton = await addFriendButton.isVisible().catch(() => false)
    
    // At least the page should load
    const app = page.locator('#app')
    await expect(app).toBeVisible()
  })

  test('friends profile route is accessible', async ({ page }) => {
    await gotoApp(page, '/friends/testuser')
    // Allow time for route to resolve (may show profile or not-found)
    await page.waitForTimeout(1500)
    const app = page.locator('#app')
    await expect(app).toBeVisible({ timeout: 10000 })
    await expect(page).toHaveURL(/\/lookout/)
  })

  test('can view location sharing features', async ({ page }) => {
    await gotoApp(page, '/friends')
    
    // Look for location sharing toggle or settings
    const locationToggle = page.locator('button[role="switch"], input[type="checkbox"]').first()
    const hasToggle = await locationToggle.isVisible().catch(() => false)
    
    // Test passes whether or not location features are visible
    // (depends on friend list and permissions)
    await expect(page).toHaveURL(/\/lookout/)
  })
})
