import { expect, test } from '@playwright/test';
import { flowTicket } from '../fixtures/dev-data';
import { webOrigin } from '../settings';

/**
 * AC-015.13: the loop the product exists for, on the real backend and database. A Solution its readers reported is
 * rewritten, reviewed, published, found again and rated. Alice holds every role it takes. Jira is not part of the local
 * stack; the answers of the Chatbot need the AI server and are a test of their own.
 */
const { key, title } = flowTicket(process.env.E2E_RUN_ID ?? '');
const newSteps = `Turn the ribbon, then run a cleaning card (${key}).`;

test('AC-015.13 a reported Solution is updated, approved, found by search and rated', async ({ page }) => {
  await test.step('the writer finds the reported Solution and submits a new version', async () => {
    await page.goto(`${webOrigin}/solutions?status=NEEDS_UPDATE`);
    await page.getByRole('link', { name: title, exact: true }).click();
    await page.getByRole('button', { name: 'Update Solution' }).click();
    await expect(page.getByRole('heading', { name: `${key} · Version 2` })).toBeVisible();
    await page.getByLabel('Resolution steps').fill(newSteps);
    await page.getByRole('button', { name: 'Submit' }).click();
    await expect(page.getByText('Solution submitted. It is now waiting for review.')).toBeVisible();
  });

  await test.step('the Project Manager approves it from the Review Queue', async () => {
    // Newest first: tickets left by failed runs must not push this one to page 2.
    await page.goto(`${webOrigin}/review?tab=queue&sort=enteredQueueAt%2Cdesc`);
    await page.getByRole('row', { name: new RegExp(key) }).getByRole('link', { name: key }).click();
    await expect(page.getByText(newSteps)).toBeVisible();
    await page.getByRole('button', { name: 'Approve', exact: true }).click();
    await page.getByRole('dialog').getByRole('button', { name: 'Approve ticket' }).click();
    await expect(page.getByText('1 ticket(s) approved and published.')).toBeVisible();
  });

  await test.step('a colleague finds the new version only, reads it and says that it helped', async () => {
    await page.goto(`${webOrigin}/solutions`);
    await page.getByRole('searchbox', { name: 'Search' }).fill(title);
    await page.keyboard.press('Enter');
    const results = page.getByRole('region', { name: 'Results' });
    const card = results.getByRole('article').filter({ hasText: title });
    await expect(card).toHaveCount(1);
    await card.getByRole('link', { name: title }).click();
    await expect(page.getByText(newSteps)).toBeVisible();
    await expect(page.getByText('Published', { exact: true }).first()).toBeVisible();
    await page.getByRole('button', { name: 'Give feedback' }).click();
    const dialog = page.getByRole('dialog');
    await dialog.getByRole('button', { name: 'Helpful', exact: true }).click();
    await dialog.getByRole('button', { name: 'Send' }).click();
    await expect(dialog).toBeHidden();
  });

  await test.step('the rating stands on the Solutions screen', async () => {
    await page.goto(`${webOrigin}/solutions?status=PUBLISHED`);
    await expect(page.getByRole('row', { name: new RegExp(title) })).toContainText('100% (1)');
  });
});

test('AC-015.14 the Chatbot answers from the published Solution', async ({ page }) => {
  test.skip(!process.env.E2E_AI, 'needs the AI server: set E2E_AI=1 when Ollama is running');
  test.setTimeout(120_000);
  await page.goto(`${webOrigin}/chatbot`);
  await page.getByRole('textbox', { name: 'Question', exact: true }).fill(`${title}. What do I do?`);
  await page.keyboard.press('Enter');
  // The cited Solution stands open under the answer; its text names this run, so no older one can pass.
  await expect(page.getByText(newSteps).first()).toBeVisible({ timeout: 90_000 });
});
