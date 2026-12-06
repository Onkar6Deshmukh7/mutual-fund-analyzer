import {test,expect as baseExpect} from '@playwright/test';

test.setTimeout(180000);
const expect=baseExpect.configure({timeout:30000});

test('container demo uses real accounts, sample imports, reports and deletion',async({page})=>{
  await page.goto('/');
  await expect(page.getByText('Container demo: use a dummy email', {exact:false})).toBeVisible();
  await page.getByLabel('Email address').fill(`container-${Date.now()}@example.test`);
  await page.getByLabel('Password',{exact:true}).fill('container-test-password');
  await page.getByRole('button',{name:'Create your account',exact:true}).click();
  await expect(page.getByText('LIVE CONTAINER DEMO',{exact:true})).toBeVisible();
  for(let repeat=0;repeat<2;repeat++){
    await page.getByRole('button',{name:'Try sample import',exact:true}).first().click();
    await expect(page.locator('input[type=file]')).toHaveCount(0);
    await page.getByRole('button',{name:'Import sample statement'}).click();
    await expect(page.getByText(repeat===0?'Statement imported: 22 new transactions, 0 already recorded.':'Statement imported: 0 new transactions, 22 already recorded.')).toBeVisible();
  }
  await page.reload();
  await expect(page.getByText('Your portfolio over time')).toBeVisible();
  await page.getByRole('button',{name:'Capital gains',exact:true}).click();
  await expect(page.getByRole('heading',{name:'Redemption details'})).toBeVisible();
  const downloading=page.waitForEvent('download');
  await page.getByRole('link',{name:'Download CSV'}).click();
  expect((await downloading).suggestedFilename()).toMatch(/capital-gains-\d{4}.csv/);
  await page.getByRole('button',{name:'Plan comparison',exact:true}).click();
  await expect(page.getByText('MEASURED FROM NAV HISTORY')).toBeVisible();
  await page.setViewportSize({width:390,height:844});
  expect(await page.evaluate(()=>document.documentElement.scrollWidth)).toBeLessThanOrEqual(390);
  await page.getByRole('button',{name:'Toggle navigation'}).click();
  await page.getByRole('button',{name:'Settings',exact:true}).click();
  await page.getByLabel('Type DELETE to confirm').fill('DELETE');
  await page.getByRole('button',{name:'Delete my account and data'}).click();
  await expect(page.getByRole('button',{name:'Create your account',exact:true})).toBeVisible();
});
