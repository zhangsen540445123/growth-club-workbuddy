const COLORS={founder:'#c9a36a',new:'#e88943',returning:'#78966d',iron:'#b9794f',honor:'#e2b45c'};
const LABELS={'创始会员':'founder','萌新会员':'new','老会员':'returning','铁杆会员':'iron','荣誉会员':'honor'};
function membership(state){
  const st=state||{},p=st.profile||{},i=st.identity||{},tier=i.memberTier||p.memberTier||{},role=p.role||i.role||'member',staff=role!=='member';
  const label=i.displayTag||p.displayTag||tier.label||'成长会会员',key=tier.key||LABELS[label]||'';
  return {staff:staff,canSetTag:['admin','operator','assistant'].indexOf(role)>=0&&p.canSetTag!==false&&i.canSetTag!==false,memberYear:p.memberYear||i.memberYear||'',joinedYear:p.joinedYear||i.joinedYear||'',memberYears:tier.years||'',displayTag:label,customTag:i.customTag||p.customTag||'',ornament:!staff&&COLORS[key]?{label:tier.label||label,color:COLORS[key]}:null};
}
module.exports={membership};
