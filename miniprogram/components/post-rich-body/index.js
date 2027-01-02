const images=require('../../services/member-image');
Component({
  behaviors:[require('../../behaviors/appearance')],
  properties:{nodes:{type:Array,value:[]},ownerKey:{type:String,value:''}},
  data:{renderNodes:[]},
  observers:{'nodes,ownerKey':function(){this.render();}},
  lifetimes:{attached:function(){this.hidden=false;this.render();},detached:function(){this.hidden=true;this.turn=(this.turn||0)+1;}},
  pageLifetimes:{hide:function(){this.hidden=true;this.turn=(this.turn||0)+1;this.setData({renderNodes:[]});},show:function(){this.hidden=false;this.render();}},
  methods:{
    render:async function(){
      if(this.hidden)return;
      const turn=this.turn=(this.turn||0)+1;
      function placeholders(nodes){return (nodes||[]).map(node=>node.name==='img'?{type:'text',text:'[配图加载中…]'}:Object.assign({},node,node.children?{children:placeholders(node.children)}:{}));}
      this.setData({renderNodes:placeholders(this.data.nodes)});
      async function prepare(nodes){return Promise.all((nodes||[]).map(async node=>{
        if(node.type==='text')return {type:'text',text:node.text};
        const attrs=Object.assign({},node.attrs||{});
        if(node.name==='img'){
          try{attrs.src=await images.load(attrs.src);}catch(e){return {type:'text',text:'[配图暂时无法加载]'};}
        }
        return {type:'node',name:node.name,attrs:attrs,children:await prepare(node.children)};
      }));}
      const nodes=await prepare(this.data.nodes);
      if(!this.hidden&&turn===this.turn)this.setData({renderNodes:nodes});
    }
  }
});
