function fitImage(width,height,availableWidth){
  width=Number(width);height=Number(height);availableWidth=Number(availableWidth);
  if(!(width>0&&height>0&&availableWidth>0))return {width:0,height:0};
  const scale=Math.min(1,availableWidth/width,160/height);
  return {width:width*scale,height:height*scale};
}
module.exports={fitImage};
