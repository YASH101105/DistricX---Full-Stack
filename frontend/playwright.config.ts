import {defineConfig,devices} from '@playwright/test'
export default defineConfig({
 testDir:'./tests',timeout:60000,expect:{timeout:10000},fullyParallel:false,workers:1,retries:0,
 forbidOnly:!!process.env.CI,reporter:'list',
 use:{baseURL:process.env.DISTRICTX_WEB_URL||'http://127.0.0.1:14176',trace:'off',screenshot:'only-on-failure',
  launchOptions:process.env.PLAYWRIGHT_EXECUTABLE_PATH?{executablePath:process.env.PLAYWRIGHT_EXECUTABLE_PATH}:{}},
 projects:[{name:'desktop',use:{...devices['Desktop Chrome']}},{name:'mobile',use:{...devices['Pixel 7']}}]
})
