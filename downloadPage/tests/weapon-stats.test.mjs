import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { build } from 'esbuild';
import { csvText } from '../src/csv.ts';

// Bundle the navigation alias dependency using the same resolver as the browser build.
const bundle = await build({entryPoints:['src/weaponStats.ts'],bundle:true,write:false,format:'esm',platform:'browser'});
const {parseWeaponTable, rankWeapons, weaponRows, formatWeaponState, distanceNotice, sampleAt, nearestDistance,
  unionMeters, deltaFrom, statesForCharacter, isUnlistedWeapon, resolveWeaponAvatarId, weaponKey} =
  await import('data:text/javascript;base64,' + Buffer.from(bundle.outputFiles[0].contents).toString('base64'));

const data = parseWeaponTable(JSON.parse(readFileSync('public/data/weapons/weapons-v1.json','utf8')));
test('English queries preserve source identities and ranking data', () => {
  const samples = JSON.parse(readFileSync('tests/weapon-queries.json', 'utf8'));
  for (const [input, source] of samples) {
    const rows = query => rankWeapons(data,'dps',10,false,query);
    const entity = data.rows.some(row => row.name === source);
    const expected = source === null ? [] : entity
      ? rankWeapons({...data, rows: data.rows.filter(row => row.name === source)}, 'dps', 10, false, '')
      : rows(source);
    assert.equal(expected.length > 0, source !== null, input);
    const actual = rows(input);
    assert.deepEqual(actual, expected, input);
    const csv = samples => csvText(weaponRows(data, {samples, metric: 'dps'}));
    assert.equal(csv(actual), csv(expected), input);
  }
});
test('source distances and enhanced states stay separate', () => {
  const base = rankWeapons(data,'dps',10,true,'');
  assert.equal(base.length,23);
  const tied=rankWeapons(data,'dps',25,false,'');
  assert.deepEqual(tied.slice(0,3).map(s=>s.rank),[1,1,3]);
  assert.deepEqual(weaponRows(data,{samples:tied,metric:'dps'}).slice(1,4).map(r=>r[3]),[1,1,3]);
  assert.equal(rankWeapons(data,'dps',15,true,'').length,3);
  assert.equal(rankWeapons(data,'ttk210',50,true,'艾卡').length,0);
  assert.equal(rankWeapons(data,'ttk210',50,false,'艾卡').length,3);
  assert.equal(rankWeapons(data,'ttk230',10,false,'米雪儿').length,6);
  assert.equal(base.find(({row})=>row.name==='米雪儿').row.dps[0],287);
  assert.throws(()=>parseWeaponTable({...data,rows:[...data.rows,data.rows[0]]}));
});
test('a previous revision or a partial snapshot cannot replace a complete table', () => {
  assert.throws(() => parseWeaponTable(data, data.revision + 1));
  assert.throws(() => parseWeaponTable({...data, rows:data.rows.slice(0,-1)}));
  assert.throws(() => parseWeaponTable({...data, sampleCount:data.sampleCount+1}));
  const rows=data.rows.slice(1);
  assert.throws(() => parseWeaponTable({...data,rows,stateCount:rows.length,sampleCount:data.sampleCount-5}));
});
test('full export and filtered ranking, no extrapolated head values', () => {
  const rows = weaponRows(data);
  assert.equal(rows.length,476);
  assert.ok(rows.every(r=>r.length===30));
  assert.deepEqual(rows[1].slice(25,27),['0.0863','2.504']);
  assert.deepEqual(rows[1].slice(10,15),[287,691,777,36,42]);
  assert.ok(rows[2].slice(13,25).every(n=>n===null));
  const metric='ttk230';
  const samples=rankWeapons(data,metric,20,true,'');
  const filtered=weaponRows(data,{samples,metric});
  assert.equal(filtered.length,24);
  assert.equal(filtered[1][3],1);
  assert.ok(filtered.slice(2).every((r,i)=>r[12]>=filtered[i+1][12]));
});
test('CSV preserves zero, BOM, quotes and blocks spreadsheet formulas', () => {
  assert.equal(csvText([['=A','1,2','a"b',0,null]]), '\uFEFF"\'=A","1,2","a""b","0",""\r\n');
});

test('local aliases, display states and empty search causes', () => {
  const search = (q,base=true) => rankWeapons(data,'dps',10,base,q);
  assert.deepEqual(['无','无/多重射击','无-三觉','伤害-三觉'].map(formatWeaponState),['基础','多重射击','三觉','伤害 + 三觉']);
  for (const term of [' 糖猫 ', 'M4A1', '米雪儿']) assert.equal(search(term)[0].row.name, '米雪儿');
  assert.equal(search('珐格兰丝')[0].row.name, '珐格兰斯');
  assert.deepEqual(search(' InSpEcToR ',false), search('米雪儿',false));
  assert.equal(search('香水',false).length,6);
  assert.equal(search('射速').length, 0);
  assert.ok(search('射速',false).length > 0);
  assert.equal(search('伤害 + 三觉',false)[0].row.name, '米雪儿');
  assert.equal(search('constructor').length, 0);
  assert.equal(isUnlistedWeapon(data,'心夏'),true);
  assert.equal(isUnlistedWeapon(data,'谢幕曲'),true);
  assert.equal(isUnlistedWeapon(data,' Quasar '),true);
  assert.equal(isUnlistedWeapon(data,'FINALE'),true);
  assert.equal(isUnlistedWeapon(data,'Quasar.mp3'),false);
  assert.equal(isUnlistedWeapon(data,''),false);
  assert.equal(resolveWeaponAvatarId('静风'),null);
  assert.equal(resolveWeaponAvatarId('珐格兰斯'),120);
  assert.equal(new Set(data.rows.map(weaponKey)).size,95);
});

test('missing distances stay absent and comparison sign follows side order', () => {
  const [a]=statesForCharacter(data,'艾卡'), [b]=statesForCharacter(data,'明');
  assert.deepEqual(unionMeters(a,b),[10,15,20,25,30,40,50]);
  assert.equal(sampleAt(b,15),null);
  assert.equal(sampleAt(a,40),null);
  assert.equal(nearestDistance(b,15),10);
  assert.equal(distanceNotice(data,10,true),null);
  assert.match(distanceNotice(data,15,true),/腰射/);
  assert.match(distanceNotice(data,50,false),/独头弹/);
  assert.equal(deltaFrom(sampleAt(a,10),b.ttk210[0],'ttk210'),-deltaFrom(sampleAt(b,10),a.ttk210[0],'ttk210'));
  assert.equal(deltaFrom(sampleAt(a,10),a.dps[0],'dps'),0);
});

test('only verified weapon mappings follow new rows and range coverage', () => {
  const next = structuredClone(data);
  const row = {...data.rows.find(r => r.state === '无'), name: '心夏'};
  next.rows.push(row);
  next.stateCount++;
  next.sampleCount += row.meters.length;
  next.revision++;
  assert.deepEqual(rankWeapons(parseWeaponTable(next,data),'dps',10,true,'Quasar'),[]);
  assert.equal(isUnlistedWeapon(next,'空境'),true);
  next.ranking.weapons.find(w => w.zh === '空境').target = '心夏';
  next.ranking.weapons.push({zh:'测试武器',en:'New Weapon',target:'千代'});
  next.ranking.weaponCount++;
  next.ranking.ranges[15] = 'STANDARD';
  next.ranking.ranges[20] = 'HIP_FIRE_ONLY';
  const parsed = parseWeaponTable(next,data);
  for (const q of ['心夏','Kokona','空境',' Quasar ','测试武器','new_weapon']) {
    const name = ['测试武器','new_weapon'].includes(q) ? '千代' : '心夏';
    assert.deepEqual(rankWeapons(parsed,'dps',10,true,q).map(s => s.row.name),[name]);
    assert.equal(isUnlistedWeapon(parsed,q),false);
  }
  assert.equal(distanceNotice(parsed,15,true),null);
  assert.match(distanceNotice(parsed,20,true,true),/hip fire/);
});

test('legacy snapshots remain readable; damaged metadata cannot replace a valid table', () => {
  const {ranking, ...legacy} = data;
  assert.deepEqual(rankWeapons(parseWeaponTable(legacy),'dps',10,true,'Inspector').map(s => s.row.name),['米雪儿']);
  assert.equal(isUnlistedWeapon(legacy,'Quasar'),true);
  assert.throws(() => parseWeaponTable(legacy,data));
  const removed = structuredClone(data);
  removed.ranking.weapons.find(w => w.zh === '警探').target = null;
  assert.equal(isUnlistedWeapon(parseWeaponTable(removed,data),'Inspector'),true);
  assert.deepEqual(rankWeapons(removed,'dps',10,true,'警探'),[]);
  for (const change of [r => delete r.ranges, r => delete r.ranges[10], r => r.ranges[15] = 'UNKNOWN',
      r => r.weapons.pop(), r => delete r.weapons[0].target, r => r.weapons[0].target = '心夏',
      r => r.weapons[0].target = '信', r => r.weapons[0].en = 'QUA_sar', r => r.weapons[0].en = 'Kokona']) {
    const invalid = structuredClone(ranking);
    change(invalid);
    assert.throws(() => parseWeaponTable({...data,revision:data.revision+1,ranking:invalid},data));
  }
  assert.throws(() => parseWeaponTable({...data,ranking:null}));
});
