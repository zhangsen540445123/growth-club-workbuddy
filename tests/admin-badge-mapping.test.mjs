import test from 'node:test';
import assert from 'node:assert/strict';
import {moveArtwork} from '../admin-web/src/badge-mapping.mjs';
const slots=[{key:'first',imageId:'one'},{key:'dream',imageId:'two'},{key:'new',imageId:null}];
test('occupied slots swap without changing order or keys',()=>{const result=moveArtwork(slots,{key:'first'},'dream');assert.deepEqual(result.map(s=>s.key),['first','dream','new']);assert.deepEqual(result.map(s=>s.imageId),['two','one',null]);assert.equal(slots[0].imageId,'one');});
test('occupied slot moves into empty slot',()=>{assert.deepEqual(moveArtwork(slots,{key:'first'},'new').map(s=>s.imageId),[null,'two','one']);});
test('pending replaces occupied image, leaving displaced image unassigned',()=>{assert.deepEqual(moveArtwork(slots,{imageId:'pending'},'first').map(s=>s.imageId),['pending','two',null]);});
test('self, outside and empty source cause no change',()=>{assert.equal(moveArtwork(slots,{key:'first'},'first'),slots);assert.equal(moveArtwork(slots,{key:'first'},null),slots);assert.equal(moveArtwork(slots,{key:'new'},'first'),slots);});
