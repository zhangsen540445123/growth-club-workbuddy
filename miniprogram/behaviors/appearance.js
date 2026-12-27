const appearance=require('../services/appearance');
const core=require('../utils/appearance-core');
let cachedTheme,cachedData;
function memberData(theme){
  if(cachedTheme!==theme){cachedTheme=theme;cachedData={themeStyle:core.styleText(theme,'member'),themeAssets:theme.assets,themeIconAtlas:theme.iconAtlas,themeTokens:theme.tokens,themePreset:theme.basePreset};}
  return cachedData;
}
function attach(){if(this.__appearanceOff)return;this.__appearanceOff=appearance.subscribe(theme=>{
  if(this.__appearanceTheme===theme)return;
  this.__appearanceTheme=theme;
  // Icons only render the atlas; copying the full CSS into every feed icon is costly.
  this.setData(this.updateThemeIcon?{themeIconAtlas:theme.iconAtlas,themePreset:theme.basePreset}:memberData(theme));
  if(this.updateThemeIcon)this.updateThemeIcon();
});}
function detach(){if(this.__appearanceOff)this.__appearanceOff();this.__appearanceOff=null;}
module.exports=Behavior({
  data:{themeStyle:'',themeAssets:{},themeIconAtlas:'',themeTokens:{},themePreset:'forest-original-v1'},
  lifetimes:{attached:attach,detached:detach},
  pageLifetimes:{show:attach,hide:detach},
  methods:{onLoad:attach,onUnload:detach,initAppearance:attach,disposeAppearance:detach}
});
