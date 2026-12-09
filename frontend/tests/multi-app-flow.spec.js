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

  test('edits twice, views version history, undoes, redoes, and handles stale restore conflict', async ({ page }) => {
    await page.request.put('/api/cache/capacity', { data: { capacity: 4 } });
    await page.goto('/');

    await page.getByTestId('open-app-Hospital Management System').click();
    const page1Nav = page.getByTestId('page-nav-1');
    const page0Nav = page.getByTestId('page-nav-0');
    await expect(page1Nav).toBeVisible();

    await page1Nav.click();
    await expect(page.getByTestId('viewer-page-name')).toBeVisible();

    // Edit twice -> 2 snapshots + live version (3 versions total)
    await page.getByTestId('edit-page-btn').click();
    await page.getByTestId('editor-page-title').fill('Doctors Edit 1');
    await page.getByTestId('save-page-btn').click();
    await expect(page.getByTestId('viewer-page-name')).toHaveText('Doctors Edit 1');

    await page.getByTestId('edit-page-btn').click();
    await page.getByTestId('editor-page-title').fill('Doctors Edit 2');
    await page.getByTestId('save-page-btn').click();
    await expect(page.getByTestId('viewer-page-name')).toHaveText('Doctors Edit 2');

    // Open history and verify snapshots + live version
    await page.getByTestId('toggle-history-btn').click();
    await expect(page.getByTestId('version-history-list')).toBeVisible();
    await expect(page.getByTestId('history-item-v1')).toBeVisible();
    await expect(page.getByTestId('history-item-v2')).toBeVisible();

    await page.getByTestId('view-snapshot-v1').click();
    await expect(page.getByTestId('snapshot-viewer')).toBeVisible();

    // Undo -> restores Doctors Edit 1, cache MISS then HIT
    await page.getByTestId('undo-btn').click();
    await expect(page.getByTestId('viewer-page-name')).toHaveText('Doctors Edit 1');
    await expect(page.getByTestId('cache-status-badge')).toContainText('X-Cache: MISS');

    await page0Nav.click();
    await expect(page.getByTestId('cache-status-badge')).toBeVisible();
    await page1Nav.click();
    await expect(page.getByTestId('cache-status-badge')).toContainText('X-Cache: HIT');

    // Wait: switching pages clears Redo, so test Redo right after Undo!
    await page.getByTestId('undo-btn').click();
    await expect(page.getByTestId('viewer-page-name')).toHaveText('Doctors Edit 2');
    await page.getByTestId('redo-btn').click();
    await expect(page.getByTestId('viewer-page-name')).toHaveText('Doctors Edit 1');

    // Force a stale-version conflict before clicking Undo
    const apps = await (await page.request.get('/api/applications')).json();
    const hms = apps.find((a) => a.name === 'Hospital Management System');
    const schemas = await (await page.request.get(`/api/applications/${hms.id}/schemas`)).json();
    const page1Id = schemas[1].id;
    const livePage = await (await page.request.get(`/api/schemas/${page1Id}`)).json();

    const concurrent = await page.request.put(`/api/schemas/${page1Id}`, {
      data: {
        pageName: 'Doctors',
        schemaJson: livePage.schemaJson,
        version: livePage.version,
        changeSummary: 'Concurrent edit before restore',
      },
    });
    expect(concurrent.ok()).toBeTruthy();

    await page.getByTestId('undo-btn').click();
    await expect(page.getByTestId('restore-error-alert')).toBeVisible();
    await expect(page.getByTestId('restore-reload-btn')).toBeVisible();
  });
});
