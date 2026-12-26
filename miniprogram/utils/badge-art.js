const {resolveMediaUrl}=require('./page');
const ICONS=['arrow','bell','book','bookmark','chat','check','clip','grid','heart','home','mail','pen','people','plus','search','spark','user','x'];
function fallback(badge){const b=badge||{},icon=ICONS.indexOf(b.icon)>=0?b.icon:'spark';return '/assets/ui/badge-'+icon+(b.hidden?'-hidden':'')+'.png';}
function artwork(badge){const b=badge||{},url=b.artworkUrl||'';return url.indexOf('/assets/ui/')===0?url:url?resolveMediaUrl(url):fallback(b);}
function view(badge){const b=badge||{};return Object.assign({},b,{key:b.key||b.badgeKey||b.badge_key,art:artwork(b),fallbackArt:fallback(b)});}
module.exports={fallback,artwork,view};
