const time = require('../app/src/main/assets/offline_time_202.js')
const assert = require('node:assert/strict')
const data = {work_date:'2026-12-28',start_time:'23:00',end_date:'2026-12-29',end_time:'01:30',break_minutes:'30',billable_km:'12.55',km_rate:'0.80',fk_soc:'9',appointment_id:'12',description:'RC2 Test',billable:1}
const payload = time.buildTimePayload(data,[{id:12,customer_id:9}])
assert.equal(time.duration(payload.data),120)
assert.equal(payload.preview,'10.04')
const body = 'client_id=android-rc2-offline-001&kind=time&payload='+encodeURIComponent(JSON.stringify(payload.data))
if(process.argv[2]) require('node:fs').writeFileSync(process.argv[2], body)
else {
  const expected = require('node:fs').readFileSync(require('node:path').join(__dirname, '../app/src/androidTest/assets/offline-time.txt'),'utf8').trim()
  assert.equal(body, expected)
  console.log('RC2 time payload validated')
}
