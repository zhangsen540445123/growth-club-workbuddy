const { upload } = require('../../services/request');
const { toast } = require('../../utils/errorMap');
const { mediaUrl } = require('../../utils/page');

function previewUrl(value) {
  const text = String(value || '');
  if (!text) return '';
  if (/^(https?:|wxfile:|data:)/i.test(text)) return text;
  if (text.indexOf('/api/') === 0) return mediaUrl('', text);
  return '';
}

Component({
  properties: {
    path: {
      type: String,
      value: '',
      observer: function (value) {
        this.setData({ preview: previewUrl(value) });
      }
    },
    visibility: { type: String, value: 'public' }
  },
  data: { busy: false, preview: '' },
  methods: {
    choose: function () {
      const that = this;
      wx.chooseMedia({
        count: 1,
        mediaType: ['image'],
        sizeType: ['compressed'],
        sourceType: ['album', 'camera'],
        success: function (res) {
          const file = res.tempFiles && res.tempFiles[0];
          if (!file) return;
          that.setData({ busy: true });
          let path = file.tempFilePath;
          const finish = function (filePath) {
            upload('/files/upload', filePath, { visibility: that.data.visibility }).then(function (result) {
              const url = previewUrl(result.url) || previewUrl(filePath);
              that.setData({ path: result.path, preview: url, busy: false });
              that.triggerEvent('change', { path: result.path, url: url || result.url || filePath, file: result });
            }).catch(function (e) {
              that.setData({ busy: false });
              toast(e);
            });
          };
          if (file.size > 1200000) {
            wx.compressImage({
              src: path,
              quality: 70,
              success: function (compressed) { finish(compressed.tempFilePath); },
              fail: function () { finish(path); }
            });
          } else {
            finish(path);
          }
        },
        fail: function () {}
      });
    },
    remove: function () {
      this.setData({ path: '', preview: '' });
      this.triggerEvent('change', { path: '', url: '', file: null });
    }
  }
});
