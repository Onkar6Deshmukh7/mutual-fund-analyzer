import {test,expect} from '@playwright/test';
test('signup, sample portfolio, report export, comparison and data deletion',async({page})=>{
  await page.goto('/');
  await page.getByLabel('Email address').fill(`browser-${Date.now()}@example.test`);
  await page.getByLabel('Password',{exact:true}).fill('browser-test-password-123');
  await page.getByRole('button',{name:'Create your account',exact:true}).click();
  await expect(page.getByText('Let’s bring your portfolio together.')).toBeVisible();
  await page.getByRole('button',{name:'Explore a sample portfolio'}).click();
  await expect(page.getByText('SAMPLE PORTFOLIO',{exact:true})).toBeVisible();
  await expect(page.getByText('Your portfolio over time')).toBeVisible();
  await page.screenshot({path:'test-results/dashboard.png',fullPage:true});
  await page.getByRole('button',{name:'Capital gains',exact:true}).click();
  await expect(page.getByRole('heading',{name:'Redemption details'})).toBeVisible();
  await expect(page.getByText('Unadjusted FIFO gains for this year')).toBeVisible();
  const downloadEvent=page.waitForEvent('download');await page.getByRole('link',{name:'Download CSV'}).click();
  expect((await downloadEvent).suggestedFilename()).toMatch(/capital-gains-\d{4}.csv/);
  await page.getByRole('button',{name:'Plan comparison',exact:true}).click();
  await expect(page.getByText('MEASURED FROM NAV HISTORY')).toBeVisible();
  await page.getByRole('button',{name:'Settings',exact:true}).click();
  await page.getByLabel('Type DELETE to confirm').fill('DELETE');
  await page.getByRole('button',{name:'Delete my account and data'}).click();
  await expect(page.getByRole('button',{name:'Create your account',exact:true})).toBeVisible();
});
test('small screens retain usable navigation and account form',async({page})=>{
  await page.setViewportSize({width:390,height:844});await page.goto('/');
  await expect(page.getByLabel('Email address')).toBeVisible();
  expect(await page.evaluate(()=>document.documentElement.scrollWidth)).toBeLessThanOrEqual(390);
  await page.screenshot({path:'test-results/mobile-signup.png',fullPage:true});
});
test('synthetic PDF upload reconciles, deduplicates and exports gains',async({page})=>{
  await page.goto('/');await page.getByLabel('Email address').fill(`pdf-${Date.now()}@example.test`);
  await page.getByLabel('Password',{exact:true}).fill('pdf-browser-test-password');await page.getByRole('button',{name:'Create your account',exact:true}).click();
  for(let repeat=0;repeat<2;repeat++){
    await page.getByRole('button',{name:'Import statement',exact:true}).click();
    await page.getByLabel('CAS PDF').setInputFiles('../build/test-fixtures/synthetic-cas.pdf');
    await page.getByRole('button',{name:'Check and import statement'}).click();
    await expect(page.getByText(repeat===0?'Statement imported: 3 new transactions, 0 already recorded.':'Statement imported: 0 new transactions, 3 already recorded.')).toBeVisible();
  }
  await page.getByRole('button',{name:'Capital gains',exact:true}).click();await page.getByLabel('Financial year').selectOption('2024');
  await expect(page.getByText('₹560',{exact:true})).toBeVisible();
  await page.getByRole('button',{name:'Settings',exact:true}).click();await page.getByLabel('Type DELETE to confirm').fill('DELETE');await page.getByRole('button',{name:'Delete my account and data'}).click();
  await expect(page.getByRole('button',{name:'Create your account',exact:true})).toBeVisible();
});
