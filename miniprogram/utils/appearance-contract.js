module.exports={
  "schemaVersion": 1,
  "engineVersion": 1,
  "tokenLabels": {
    "bg":"页面背景","card":"内容背景","month":"月度主题背景","side":"侧栏与评论背景","active":"选中背景","soft":"柔和背景","brand":"品牌主色","bar":"进度与装饰","title":"标题文字","body":"正文文字","meta":"次级文字","line":"分割线","action":"次级按钮文字","link":"链接与回应","sky":"辅助蓝色","cool":"已学背景","success":"成功状态","warning":"警告状态","danger":"错误与删除","dangerBg":"错误背景","unread":"未读提醒","onBrand":"主按钮文字","video":"视频背景","addInk":"底栏加号文字"
  },
  "styleRules": {
    "member": {
      "bodyFontSize":{"label":"正文字号","min":14,"max":18,"step":1,"unit":"px"},
      "bodyLineHeight":{"label":"正文行高","min":1.4,"max":1.9,"step":0.05,"unit":""},
      "headingSize":{"label":"页面标题","min":18,"max":26,"step":1,"unit":"px"},
      "cardRadius":{"label":"卡片圆角","min":0,"max":24,"step":1,"unit":"px"},
      "sheetRadius":{"label":"弹层圆角","min":0,"max":24,"step":1,"unit":"px"},
      "buttonRadius":{"label":"按钮圆角","min":0,"max":24,"step":1,"unit":"px"},
      "contentPadding":{"label":"页面横向留白","min":8,"max":24,"step":1,"unit":"px"},
      "cardPadding":{"label":"卡片内边距","min":8,"max":24,"step":1,"unit":"px"},
      "progressHeight":{"label":"进度条高度","min":4,"max":12,"step":1,"unit":"px"}
    },
    "admin": {
      "bodyFontSize":{"label":"正文字号","min":14,"max":18,"step":1,"unit":"px"},
      "bodyLineHeight":{"label":"正文行高","min":1.4,"max":1.9,"step":0.05,"unit":""},
      "headingSize":{"label":"页面标题","min":18,"max":26,"step":1,"unit":"px"},
      "panelRadius":{"label":"面板圆角","min":0,"max":24,"step":1,"unit":"px"},
      "panelPadding":{"label":"面板内边距","min":8,"max":32,"step":1,"unit":"px"},
      "buttonRadius":{"label":"按钮圆角","min":0,"max":24,"step":1,"unit":"px"},
      "sidebarWidth":{"label":"桌面侧栏宽度","min":175,"max":238,"step":1,"unit":"px"}
    }
  },
  "assetSlots": {
    "member.heroTree":{"label":"首页树形插画","width":360,"height":390,"builtin":"tree.png"},
    "member.growthGift":{"label":"成长盲盒礼盒","width":300,"height":300,"builtin":"gift.png"}
  },
  "iconNames":["arrow","bell","book","bookmark","chat","check","chevron","clip","grid","heart","hide","home","image","link","mail","pen","people","pin","plus","search","share","spark","star","tag","trash","user","x"],
  "iconRoles":{"green":"brand","sage":"bar","tab":"meta","muted":"meta","on":"brand","white":"onBrand","gold":"bar","title":"title","link":"link","add":"addInk"},
  "legacyColors": {
    "3b5436":"brand","78966d":"bar","f8f8f2":"bg","e7eddf":"soft","e1e7da":"line","e88943":"bar","293a2a":"body","edf1e7":"side","cbd8c3":"line","71866a":"meta","f4e5e1":"dangerBg","965e50":"danger","dbe7d2":"active","8a9c81":"meta","edf1e8":"active","edf0e9":"line","d8e2d3":"line","263a28":"title","f1e9db":"month","806844":"action","ffffff":"card","000000":"video","62745b":"meta","e9ece4":"line","dce5d6":"line","71816b":"meta","a7b2a1":"meta","f0f5eb":"active","f1f5ed":"soft","a12d2d":"danger","c9d2c4":"line","f4efe1":"soft","e1e8dc":"bg","2f4630":"title","e5e9df":"line","84917e":"meta","e3ebdb":"soft","dce3d5":"line","172718":"title","f7e6c6":"month","1b211e":"title","c9783f":"action","f2f4ee":"bg","9aa69a":"meta","8b9887":"meta","c7d7bf":"line","fbfcf8":"card","344b30":"title","859180":"meta","75836e":"meta","eaf0e5":"soft","5b6d55":"meta","a8b5a0":"line","f1f4ec":"bg","7c8b74":"meta","43563f":"body","fffaf0":"card","28412b":"title","e35b4a":"unread","202124":"title","4285f4":"link","333333":"title","eef2e9":"soft","5c7255":"meta","39533a":"title","d4e0cc":"active","778370":"meta","64805b":"link","edf2e8":"cool","bf7150":"brand","f5f6ef":"side","f1ebdd":"soft","795e39":"action","757575":"meta","fff4e8":"month","805d35":"action","e9eee3":"soft","a5b99d":"bar","f8e9d6":"soft","b67538":"action","253a2b":"video","efe4cf":"side"
  },
  "presets": {
    "forest-original-v1": {
      "name":"森林绿原版",
      "tokens":{"bg":"#F8F8F2","card":"#FFFFFF","month":"#E7EDDF","side":"#EDF1E7","active":"#DBE7D2","soft":"#E7EDDF","brand":"#3B5436","bar":"#78966D","title":"#3B5436","body":"#293A2A","meta":"#71866A","line":"#E1E7DA","action":"#3B5436","link":"#3B5436","sky":"#4285F4","cool":"#EDF2E8","success":"#3B5436","warning":"#806844","danger":"#965E50","dangerBg":"#F4E5E1","unread":"#E35B4A","onBrand":"#FFFFFF","video":"#111111","addInk":"#FFFFFF"},
      "styles":{"member":{"bodyFontSize":16,"bodyLineHeight":1.6,"headingSize":23,"cardRadius":16,"sheetRadius":24,"buttonRadius":12,"contentPadding":14,"cardPadding":16,"progressHeight":5},"admin":{"bodyFontSize":14,"bodyLineHeight":1.65,"headingSize":26,"panelRadius":13,"panelPadding":22,"buttonRadius":8,"sidebarWidth":238}}
    },
    "orange-light-v1.3": {
      "name":"橙光浅色 V1.3",
      "tokens":{"bg":"#FCFAF7","card":"#FFFFFF","month":"#FFF3E4","side":"#FFF5E9","active":"#FFE6C5","soft":"#FFF0DC","brand":"#EE7421","bar":"#F2AC62","title":"#302F2C","body":"#45433F","meta":"#716B63","line":"#EDE8E1","action":"#9A480D","link":"#30688A","sky":"#4A99D4","cool":"#EDF5FA","success":"#30688A","warning":"#9A480D","danger":"#A12D2D","dangerBg":"#FCEDE6","unread":"#E35B4A","onBrand":"#FFFFFF","video":"#111111","addInk":"#613415"},
      "styles":{"member":{"bodyFontSize":16,"bodyLineHeight":1.75,"headingSize":20,"cardRadius":16,"sheetRadius":20,"buttonRadius":10,"contentPadding":16,"cardPadding":16,"progressHeight":5},"admin":{"bodyFontSize":16,"bodyLineHeight":1.75,"headingSize":20,"panelRadius":12,"panelPadding":20,"buttonRadius":10,"sidebarWidth":210}}
    }
  }
};
