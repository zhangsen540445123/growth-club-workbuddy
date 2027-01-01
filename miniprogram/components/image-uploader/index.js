const { upload } = require('../../services/request');
const { toast } = require('../../utils/errorMap');
const { mediaUrl } = require('../../utils/page');
const { fitImage } = require('../../utils/image-size');
const images = require('../../services/member-image');

function previewUrl(value) {
  const text = String(value || '');
  if (!text) return '';
  if (/^(https?:|wxfile:|data:)/i.test(text)) return text;
  if (text.indexOf('/api/') === 0) return mediaUrl('', text);
  return mediaUrl(text);
}

Component({behaviors:[require('../../behaviors/appearance')],
  properties: {
    path: {
      type: String,
      value: '',
      observer: function (value) {
        if (!this.data.localPath) this.setPreview(previewUrl(this.data.previewSrc || value));
      }
    },
    localPath: {
      type: String,
      value: '',
      observer: function (value) {
        this.setPreview(previewUrl(value || this.data.previewSrc || this.data.path));
      }
    },
    selectedName: { type: String, value: '', observer: function (value) { this.setData({ fileName: value || '' }); } },
    previewSrc: { type: String, value: '', observer: function (value) { this.setPreview(previewUrl(this.data.localPath || value || this.data.path)); } },
    deferred: { type: Boolean, value: false },
    visibility: { type: String, value: 'public' },
    showPreview: { type: Boolean, value: true },
    removable: { type: Boolean, value: false },
    disabled: { type: Boolean, value: false }
  },
  data: { busy: false, preview: '', fileName: '', previewWidth: 0, previewHeight: 0 },
  methods: {
    setPreview: function (value) {
      this.previewSource=value;
      if(images.protectedUrl(value)){
        images.load(value).then(url=>{if(this.previewSource===value&&this.data.preview!==url)this.setData({preview:url,previewWidth:0,previewHeight:0});}).catch(()=>{if(this.previewSource===value)this.triggerEvent('previewerror');});
        return;
      }
      if (value !== this.data.preview) this.setData({ preview: value, previewWidth: 0, previewHeight: 0 });
    },
    imageLoad: function (e) {
      const that=this,src=this.data.preview,detail=e.detail||{};
      if(e.currentTarget&&e.currentTarget.dataset.src&&e.currentTarget.dataset.src!==src)return;
      this.createSelectorQuery().select('.upload-preview-frame').boundingClientRect(function(rect){
        if(!rect||that.data.preview!==src)return;
        const size=fitImage(detail.width,detail.height,rect.width);
        that.setData({previewWidth:size.width,previewHeight:size.height});
      }).exec();
    },
    imageError: function (e) {
      if(e.currentTarget&&e.currentTarget.dataset.src!==this.data.preview)return;
      this.triggerEvent('previewerror');
    },
    choose: function () {
      if (this.data.busy || this.data.disabled) return;
      const that = this;
      wx.chooseMedia({
        count: 1,
        mediaType: ['image'],
        sizeType: ['compressed'],
        sourceType: ['album', 'camera'],
        success: function (res) {
          if (that.data.disabled) return;
          const file = res.tempFiles && res.tempFiles[0];
          if (!file) return;
          const fileName = file.name || String(file.tempFilePath || '').split('/').pop() || '图片';
          that.setData({ busy: true });
          let path = file.tempFilePath;
          const finish = function (filePath) {
            if (that.data.deferred) {
              const ready = function (savedPath) {
                that.setData({ localPath: savedPath, fileName: fileName, busy: false });
                that.setPreview(previewUrl(savedPath));
                that.triggerEvent('change', { path: that.data.path, url: previewUrl(savedPath), localPath: savedPath, fileName: fileName, pending: true });
                toast({ message: '图片已就绪，提交后保存到云端' });
              };
              if (/^(https?:\/\/(?!tmp\/|usr\/)|data:)/i.test(filePath)) return ready(filePath);
              wx.getFileSystemManager().saveFile({
                tempFilePath: filePath,
                success: function (saved) { ready(saved.savedFilePath); },
                fail: function () { that.setData({ busy: false }); toast({ message: '图片保存失败，请重新选择' }); }
              });
              return;
            }
            that.triggerEvent('select', { url: filePath });
            upload('/files/upload', filePath, { visibility: that.data.visibility }).then(function (result) {
              const url = previewUrl(result.url) || previewUrl(filePath);
              that.setData({ path: result.path, fileName: fileName, busy: false });
              that.setPreview(url);
              that.triggerEvent('change', { path: result.path, url: url || result.url || filePath, file: result });
            }).catch(function (e) {
              that.setData({ busy: false });
              that.triggerEvent('error');
              toast(e);
            });
          };
          if (file.size > 1200000) {
            wx.compressImage({
              src: path,
              quality: 70,
              success: function (compressed) { finish(compressed.tempFilePath); },
              fail: function () {
                if (!that.data.deferred || file.size <= 2 * 1024 * 1024) return finish(path);
                that.setData({ busy: false });
                toast({ message: '当前微信无法压缩这张图片，请选择 2 MB 以内的 JPG/PNG' });
              }
            });
          } else {
            finish(path);
          }
        },
        fail: function () {}
      });
    },
    uploadPending: function (onProgress) {
      const that = this, localPath = this.data.localPath;
      if (!localPath) return Promise.resolve({ path: this.data.path, url: this.data.preview });
      const progress = typeof onProgress === 'function' ? onProgress : function () {};
      this.setData({ busy: true });
      progress('正在处理图片…');
      progress('正在上传图片…');
      return upload('/files/upload', localPath, { visibility: this.data.visibility }).then(function (result) {
        progress('图片已上传');
        that.setData({ busy: false });
        return result;
      }, function (error) {
        that.setData({ busy: false });
        throw error;
      });
    },
    remove: function () {
      this.setData({ path: '', localPath: '', fileName: '' });
      this.setPreview('');
      this.triggerEvent('change', { path: '', url: '', localPath: '', fileName: '', file: null });
    }
  }
});
