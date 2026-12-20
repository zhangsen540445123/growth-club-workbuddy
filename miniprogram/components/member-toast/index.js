const toast=require('../../utils/toast');

Component({
  data:{items:[]},
  lifetimes:{
    attached:function(){
      const that=this;
      this.unsubscribe=toast.subscribe(function(items){that.setData({items:items});});
    },
    detached:function(){if(this.unsubscribe)this.unsubscribe();}
  }
});
