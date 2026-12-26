<script setup>
import './styles/original.css';
import './styles/responsive.css';
import './styles/appearance.css';
import {onMounted,onBeforeUnmount} from 'vue';
import {startAppearance} from './appearance';
let stop;
onMounted(()=>{stop=startAppearance();});
onBeforeUnmount(()=>stop?.());
</script>
<template><router-view/></template>
