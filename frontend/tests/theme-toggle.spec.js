import { test, expect } from '@playwright/test';

test.describe('Theme Toggle', () => {
  test('toggles between light and dark mode and persists across reload', async ({ page }) => {
    await page.goto('/');

    const toggle = page.getByTestId('theme-toggle');
    const html = page.locator('html');
    const body = page.locator('body');

    await expect(toggle).toBeVisible();
    await expect(toggle).toContainText('Dark Mode');
    await expect(html).not.toHaveClass(/dark/);

    const lightBg = await body.evaluate((el) => getComputedStyle(el).backgroundColor);

    // Switch to dark mode
    await toggle.click();
    await expect(html).toHaveClass(/dark/);
    await expect(toggle).toContainText('Light Mode');
    await expect.poll(() => page.evaluate(() => localStorage.getItem('theme'))).toBe('dark');

    const darkBg = await body.evaluate((el) => getComputedStyle(el).backgroundColor);
    expect(darkBg).not.toBe(lightBg);

    // Reload and verify dark mode persists
    await page.reload();
    await expect(html).toHaveClass(/dark/);
    await expect(toggle).toContainText('Light Mode');

    // Switch back to light mode
    await toggle.click();
    await expect(html).not.toHaveClass(/dark/);
    await expect(toggle).toContainText('Dark Mode');
    await expect.poll(() => page.evaluate(() => localStorage.getItem('theme'))).toBe('light');
  });
});
