function pad(n){return n<10?'0'+n:String(n);}
function ymd(d){d=d||new Date();return d.getFullYear()+'-'+pad(d.getMonth()+1)+'-'+pad(d.getDate());}
function monday(d){d=d||new Date();const x=new Date(d.getFullYear(),d.getMonth(),d.getDate());const day=x.getDay()||7;x.setDate(x.getDate()-(day-1));return ymd(x);}
function weekLabel(w){return w?String(w).slice(0,10):'';}
function dateTime(v){if(!v)return '';return String(v).replace('T',' ').slice(0,16);}
function isLong(text){if(!text)return false;const lines=String(text).split(/\r?\n/);return lines.length>4||String(text).length>110;}
module.exports={ymd,monday,weekLabel,dateTime,isLong};
