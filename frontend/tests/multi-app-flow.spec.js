import { test, expect } from '@playwright/test';

test.describe('Multi-Application Schema Loader Flow', () => {
  test('opens imported app, verifies MISS then HIT, edits, handles 409 conflict, and shrinks cache capacity', async ({ page }) => {
    // Ensure capacity starts at 4
    await page.request.put('/api/cache/capacity', { data: { capacity: 4 } });

    await page.goto('/');

    // 1. Open the imported Hospital Management System application
    const openBtn = page.getByTestId('open-app-Hospital Management System');
    await expect(openBtn).toBeVisible();
    await openBtn.click();

    // Wait for sidebar pages to load
    const page0Nav = page.getByTestId('page-nav-0');
    const page1Nav = page.getByTestId('page-nav-1');
    const page2Nav = page.getByTestId('page-nav-2');
    await expect(page0Nav).toBeVisible();

    // 2. Read page 0 -> MISS, then page 1, then page 0 again -> HIT
    await page0Nav.click();
    await expect(page.getByTestId('cache-status-badge')).toContainText('X-Cache: MISS');

    // Read page 1 so page 0 is still in cache (capacity 4)
    await page1Nav.click();
    await expect(page.getByTestId('cache-status-badge')).toBeVisible();

    // Read page 0 again -> must be HIT
    await page0Nav.click();
    await expect(page.getByTestId('cache-status-badge')).toContainText('X-Cache: HIT');

    // 3. Edit page 0 successfully
    const currentTitle = await page.getByTestId('viewer-page-name').innerText();
    const restoredTitle = currentTitle.replace(/ \(E2E\)$/, '');
    const nextTitle = `${restoredTitle} (E2E)`;

    await page.getByTestId('edit-page-btn').click();
    await page.getByTestId('editor-page-title').fill(nextTitle);
    await page.getByTestId('save-page-btn').click();

    await expect(page.getByTestId('viewer-page-name')).toHaveText(nextTitle);
    await expect(page.getByTestId('cache-status-badge')).toContainText('X-Cache: MISS');

    // 4. Force a stale-version conflict
    // Extract page id from current cache list or API
    const appsRes = await page.request.get('/api/applications');
    const apps = await appsRes.json();
    const hms = apps.find((a) => a.name === 'Hospital Management System');
    const schemasRes = await page.request.get(`/api/applications/${hms.id}/schemas`);
    const schemas = await schemasRes.json();
    const page0Id = schemas[0].id;

    // Open editor (captures current version in editor state)
    await page.getByTestId('edit-page-btn').click();

    // Concurrent external update bumps the version in DB
    const liveRes = await page.request.get(`/api/schemas/${page0Id}`);
    const livePage = await liveRes.json();
    const concurrentUpdate = await page.request.put(`/api/schemas/${page0Id}`, {
      data: {
        pageName: restoredTitle,
        schemaJson: livePage.schemaJson,
        version: livePage.version,
        changeSummary: 'Concurrent update from E2E',
      },
    });
    expect(concurrentUpdate.ok()).toBeTruthy();

    // Try saving in the UI editor with the now-stale version -> 409 conflict alert
    await page.getByTestId('editor-page-title').fill(`${restoredTitle} (Stale)`);
    await page.getByTestId('save-page-btn').click();
    await expect(page.getByTestId('version-conflict-alert')).toBeVisible();
    await expect(page.getByTestId('reload-page-btn')).toBeVisible();

    // Reload latest version
    await page.getByTestId('reload-page-btn').click();
    await expect(page.getByTestId('viewer-page-name')).toHaveText(restoredTitle);

    // 5. Load 3 pages and shrink capacity to 2 -> see evictions
    await page0Nav.click();
    await page1Nav.click();
    await page2Nav.click();
    await expect(page.getByTestId('cache-size-capacity')).toContainText('3 / 4');

    const evictionsBefore = Number(await page.getByTestId('cache-evictions').innerText());

    await page.getByTestId('cache-capacity-input').fill('2');
    await page.getByTestId('cache-capacity-apply').click();

    await expect(page.getByTestId('cache-size-capacity')).toContainText('2 / 2');
    await expect.poll(async () => Number(await page.getByTestId('cache-evictions').innerText()))
      .toBeGreaterThan(evictionsBefore);
  });
});
