const test=require('node:test'),assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const source=fs.readFileSync(require.resolve('../../admin-web/src/views/MemberIntake.vue'),'utf8');
function fixture(fail=false){
  const csv={value:'A,13800138000'},busy={value:false},error={value:''},panel={value:'import'},result={value:null};
  const code=source.slice(source.indexOf('async function importCsv()'),source.indexOf('const importRows='));
  const run=vm.runInNewContext(code+';importCsv',{csv,busy,error,panel,result,batchYear:{value:2027},parseMemberCsv:()=>[{display_name:'A',contact:'13800138000'}],confirm:()=>true,emit:()=>{},api:{post:async()=>{if(fail)throw Error('Import failed');return {created:0,skipped:[{row:1,display_name:'A',contact:'13800138000',reason:'Duplicate'}]};}}});
  return {run,csv,busy,error,panel,result};
}
test('successful partial or skipped import clears pasted CSV and retains identified skipped rows',async()=>{const h=fixture();await h.run();assert.equal(h.csv.value,'');assert.equal(h.panel.value,'result');assert.equal(h.result.value.skipped[0].display_name,'A');assert.match(source,/item\.row/);assert.match(source,/item\.reason/);});
test('failed import retains pasted data for retry',async()=>{const h=fixture(true);await h.run();assert.equal(h.csv.value,'A,13800138000');assert.equal(h.error.value,'Import failed');assert.equal(h.busy.value,false);});
test('all-skipped results do not claim the roster was imported',()=>{assert.match(source,/<p v-if="result\.created>0"/);assert.match(source,/<p v-else class="muted">本次未添加用户/);assert.doesNotMatch(source,/名单已导入/);});
test('staff remain in the roster independently of selected member year',()=>{const source=fs.readFileSync(require.resolve('../../admin-web/src/views/Members.vue'),'utf8');assert.match(source,/item\.role!=='member'\|\|Number\(item\.memberYear\)/);});
