<template>
  <div class="badge-mini-preview">
    <div class="bp-modes" role="group" aria-label="预览场景"><button v-for="mode in modes" :key="mode.id" :class="{active:screen===mode.id}" @click="screen=mode.id">{{mode.name}}</button></div>
    <section class="bp-sheet">
      <div class="bp-handle"></div><h2>{{screen==='collection'?'我的成长收藏':screen==='detail'?selected?.name:'这一刻，值得庆祝'}}</h2>
      <template v-if="screen==='collection'"><div class="bp-summary"><small>{{new Date().getFullYear()}} · 生长值</small><h2>128</h2><p>记录参与，不衡量优秀。不排名，不扣分。</p></div><h3>成长徽章 · {{unlocked?catalog.length:0}} 枚</h3><div class="bp-medals"><button v-for="badge in catalog.filter(b=>!b.hidden||unlocked)" :key="badge.key" :class="{locked:!unlocked}" @click="select(badge)"><img :src="art(badge)" :alt="badge.name"/><b>{{badge.name}}</b><small>{{unlocked?'已获得':'待解锁'}}</small></button><div class="bp-hidden locked"><span>?</span><b>隐藏惊喜</b><small>自然发生</small></div></div></template>
      <div v-else class="bp-award"><div class="bp-art-frame"><img v-if="selected" :src="art(selected)" :alt="selected.name"/></div><small v-if="screen!=='detail'">获得{{selected?.hidden?'隐藏':''}}成长徽章</small><h2>{{selected?.name}}</h2><p>{{selected?.description}}</p><small v-if="screen==='detail'">{{unlocked?'已珍藏':'尚未解锁'}}</small><p v-else class="bp-muted">每一个真实的小进步，都值得被看见。</p><button class="bp-primary" :class="{secondary:screen==='detail'}" @click="screen='collection'">{{screen==='detail'?'返回收藏馆':'收入我的收藏'}}</button></div>
    </section>
  </div>
</template>
<script setup>
import {ref,computed,watch} from 'vue';
const props=defineProps({catalog:Array,slots:Array,images:Array,unlocked:Boolean});
const screen=ref('collection'),selectedKey=ref('');
const modes=[{id:'collection',name:'收藏'},{id:'detail',name:'详情'},{id:'award',name:'普通奖励'},{id:'hidden',name:'隐藏奖励'}];
const selected=computed(()=>props.catalog.find(b=>b.key===selectedKey.value)||props.catalog[0]);
watch(screen,mode=>{if(mode==='award'||mode==='hidden')selectedKey.value=props.catalog.find(b=>!!b.hidden===(mode==='hidden'))?.key||props.catalog[0]?.key;});
function select(badge){selectedKey.value=badge.key;screen.value='detail';}
function art(badge){const slot=props.slots.find(s=>s.key===badge.key);const url=slot?.artworkUrl||props.images.find(i=>i.id===slot?.imageId)?.url||slot?.builtinPath||'';return url.startsWith('/assets/ui/')?'/admin/badge-builtins/'+url.split('/').pop():url;}
</script>
<style scoped>
.badge-mini-preview{max-width:390px;font:16px/1.6 -apple-system,BlinkMacSystemFont,"Segoe UI",sans-serif;color:#3b5436;letter-spacing:0}.bp-modes{display:flex;flex-wrap:wrap;gap:4px;margin-bottom:12px}.bp-modes button{font-size:12px;padding:6px 8px;min-height:44px}.bp-modes .active{background:#e7eddf}.bp-sheet{padding:10px 16px 24px;background:#f8f8f2;border:1px solid #e1e7da;border-radius:8px}.bp-handle{width:34px;height:4px;background:#c9d2c4;border-radius:10px;margin:0 auto 16px}.bp-sheet h2{font-size:20px;line-height:1.4;margin:0;font-weight:700}.bp-sheet h3{font-size:16px;margin:18px 0 0}.bp-sheet p{font-size:16px;margin:0}.bp-sheet small{font-size:13px;color:#62745b}.bp-summary{padding:16px;border:0;border-radius:16px;background:linear-gradient(130deg,#e7eddf,#f4efe1);margin:15px 0 12px}.bp-summary h2{margin:0;font-size:36px}.bp-summary p,.bp-muted{color:#62745b;font-size:13px}.bp-medals{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:14px 6px;margin:14px 0}.bp-medals button,.bp-hidden{min-width:0;display:flex;flex-direction:column;align-items:center;background:transparent;border:0;padding:4px;color:#3b5436;font-size:12px;line-height:1.4}.bp-medals img{width:76px;max-width:100%;height:83.6px;object-fit:contain;margin:0 auto 5px}.bp-medals b{font-size:12px;font-weight:700;overflow-wrap:anywhere}.bp-medals small{font-size:13px}.bp-medals .locked{opacity:.48}.bp-hidden span{height:80px;font-size:44px;line-height:80px}.bp-award{text-align:center;padding:10px 4px}.bp-art-frame{width:140px;margin:10px auto}.bp-art-frame img{width:140px;height:154px;object-fit:contain;vertical-align:baseline}.bp-award h2{margin:0}.bp-award p{margin:8px 0 14px}.bp-primary{width:100%;margin-top:14px;padding:11px 16px;background:#3b5436;color:#fff;border:0;border-radius:12px;min-height:44px;font-size:16px;font-weight:600}.bp-primary.secondary{background:#e7eddf;color:#3b5436}.bp-sheet button{font-family:inherit;letter-spacing:0}.bp-sheet *{box-sizing:border-box}
@media(max-width:360px){.bp-sheet{padding-inline:12px}.bp-summary{padding:12px}}
</style>
