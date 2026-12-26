const contract=require('./appearance-contract');
function defaults(){return Object.assign({schemaVersion:1,engineVersion:1,id:'forest-original-v1',basePreset:'forest-original-v1',version:0,assets:{}},JSON.parse(JSON.stringify(contract.presets['forest-original-v1'])));}
function normalize(input){
  if(!input||input.schemaVersion!==1||(input.engineVersion||1)>1||!contract.presets[input.basePreset])throw new Error('Unsupported appearance');
  const preset=contract.presets[input.basePreset],out={schemaVersion:1,engineVersion:1,id:String(input.id||''),name:String(input.name||''),basePreset:input.basePreset,version:Number(input.version)||0,revision:Number(input.revision)||1,tokens:{},styles:{},assets:{},iconAtlas:''};
  for(const key of Object.keys(contract.tokenLabels)){const color=(input.tokens||{})[key]||preset.tokens[key];if(!/^#[0-9a-fA-F]{6}$/.test(color))throw new Error('Invalid theme color');out.tokens[key]=color;}
  for(const scope of ['member','admin']){out.styles[scope]={};for(const [key,rule]of Object.entries(contract.styleRules[scope])){const raw=((input.styles||{})[scope]||{})[key],value=raw===undefined?preset.styles[scope][key]:raw;if(typeof value!=='number'||!Number.isFinite(value)||value<rule.min||value>rule.max)throw new Error('Invalid theme style');out.styles[scope][key]=value;}}
  for(const key of Object.keys(contract.assetSlots)){const url=(input.assets||{})[key];if(url){if(!safeUrl(url))throw new Error('Invalid theme asset');out.assets[key]=url;}}
  if(input.iconAtlas){if(!safeUrl(input.iconAtlas))throw new Error('Invalid icon atlas');out.iconAtlas=input.iconAtlas;}
  return out;
}
function safeUrl(url){return typeof url==='string'&&url.length<2048&&(/^(https?:\/\/[^\s<>"']+)$/.test(url)||/^\/api\/(?:files\/public\/[A-Za-z0-9_-]+|appearance\/(?:builtin|icons)\/[A-Za-z0-9_.\/-]+)$/.test(url));}
function cssVariables(input,scope){
  const theme=normalize(input),values={};
  for(const [key,color]of Object.entries(theme.tokens))values['--gcw-'+key]=color;
  values['--gcw-addShadow']=theme.tokens.bar+'55';
  values['--gcw-cardShadow']=theme.tokens.title+'08';
  values['--gcw-celebrateShadow']=theme.tokens.title+'33';
  values['--gcw-headerBackground']=theme.tokens.bg+'F2';
  if(theme.basePreset!=='forest-original-v1')values['--gcw-uploadShadow']=theme.tokens.title+'0D';
  for(const [key,value]of Object.entries(theme.styles[scope])){
    if(theme.basePreset==='forest-original-v1'&&value===contract.presets['forest-original-v1'].styles[scope][key])continue;
    values['--gcw-'+scope+'-'+key]=value+contract.styleRules[scope][key].unit;
  }
  const forest=contract.presets['forest-original-v1'];
  for(const [hex,role]of Object.entries(contract.legacyColors)){
    if(theme.basePreset==='forest-original-v1'&&theme.tokens[role]===forest.tokens[role])continue;
    values['--gcw-legacy-'+hex]=theme.tokens[role];
  }
  for(const value of ['00000022','00000066','17271866','263a2860','28412b44','2f463029','39533a16','e8894338','f8f8f2f5','fffffff7']){
    const role=contract.legacyColors[value.slice(0,6)];
    if(theme.basePreset!=='forest-original-v1'||theme.tokens[role]!==forest.tokens[role])values['--gcw-legacy-'+value]=theme.tokens[role]+value.slice(6);
  }
  return values;
}
function styleText(theme,scope){return Object.entries(cssVariables(theme,scope)).map(([key,value])=>key+':'+value).join(';');}
function iconPosition(name,tone,size){const column=contract.iconNames.indexOf(name),row=Object.keys(contract.iconRoles).indexOf(tone);if(column<0||row<0)return '';return 'background-size:'+contract.iconNames.length*size+'px '+Object.keys(contract.iconRoles).length*size+'px;background-position:'+(-column*size)+'px '+(-row*size)+'px';}
module.exports={contract,defaults,normalize,cssVariables,styleText,safeUrl,iconPosition};
