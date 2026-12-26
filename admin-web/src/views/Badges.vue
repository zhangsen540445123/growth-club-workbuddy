<template>
  <div class="badge-tabs" role="tablist" aria-label="成长徽章管理">
    <button role="tab" :aria-selected="tab==='rules'" :class="{primary:tab==='rules'}" @click="changeTab('rules')">徽章规则</button>
    <button role="tab" :aria-selected="tab==='themes'" :class="{primary:tab==='themes'}" @click="changeTab('themes')">图片主题</button>
  </div>
  <ConfigPage v-if="tab==='rules'" :state="state" :view-year="viewYear" @refresh="$emit('refresh')"/>
  <BadgeThemes v-else ref="themeEditor" :state="state"/>
</template>
<script setup>
import {ref} from 'vue';
import ConfigPage from './ConfigPage.vue';
import BadgeThemes from '../components/BadgeThemes.vue';
defineProps({state:Object,viewYear:Number});defineEmits(['refresh']);
const tab=ref('rules'),themeEditor=ref(null);
function changeTab(next){if(tab.value===next)return;if(themeEditor.value&&!themeEditor.value.canClose())return;tab.value=next;}
</script>
<style scoped>.badge-tabs{display:flex;gap:8px;margin-bottom:18px;flex-wrap:wrap}</style>
