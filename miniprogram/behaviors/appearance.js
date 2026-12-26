const appearance=require('../services/appearance');
const core=require('../utils/appearance-core');
function attach(){if(this.__appearanceOff)return;this.__appearanceOff=appearance.subscribe(theme=>{this.setData({themeStyle:core.styleText(theme,'member'),themeAssets:theme.assets,themeIconAtlas:theme.iconAtlas,themeTokens:theme.tokens,themePreset:theme.basePreset});if(this.updateThemeIcon)this.updateThemeIcon();});}
function detach(){if(this.__appearanceOff)this.__appearanceOff();this.__appearanceOff=null;}
module.exports=Behavior({
  data:{themeStyle:'',themeAssets:{},themeIconAtlas:'',themeTokens:{},themePreset:'forest-original-v1'},
  lifetimes:{attached:attach,detached:detach},
  pageLifetimes:{show:function(){attach.call(this);}},
  methods:{onLoad:attach,onUnload:detach}
});
