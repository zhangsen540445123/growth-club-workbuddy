const {upload}=require('../../services/request');
const {toast}=require('../../utils/errorMap');
Component({
  properties:{path:{type:String,value:'',observer:function(v){this.setData({preview:v&&/^https?:\/\//.test(v)?v:''});}},visibility:{type:String,value:'public'}},
  data:{busy:false,preview:''},
  methods:{choose:function(){const that=this;wx.chooseMedia({count:1,mediaType:['image'],sizeType:['compressed'],sourceType:['album','camera'],success:function(res){const file=res.tempFiles&&res.tempFiles[0];if(!file)return;that.setData({busy:true});let path=file.tempFilePath;const finish=function(p){upload('/files/upload',p,{visibility:that.data.visibility}).then(function(r){that.setData({path:r.path,preview:r.url||p,busy:false});that.triggerEvent('change',{path:r.path,url:r.url||p,file:r});}).catch(function(e){that.setData({busy:false});toast(e);});};if(file.size>1200000){wx.compressImage({src:path,quality:70,success:function(c){finish(c.tempFilePath);},fail:function(){finish(path);}});}else finish(path);},fail:function(){}});},remove:function(){this.setData({path:'',preview:''});this.triggerEvent('change',{path:'',url:'',file:null});}}
});