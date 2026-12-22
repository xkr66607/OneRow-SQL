import type {Frame} from './ink.ts'

// Horizontal projection on a small, local luminance image. Reject flat pages,
// broad shadows and tall clusters instead of guessing the row of an equation.
export function paperRows(gray:Uint8Array, y:number):Frame[] {
 if(gray.length!==320*500||y<0||y>1000)return []
 const histogram=new Uint32Array(256)
 for(const n of gray)histogram[n]++
 let bg=0,total=0
 while(bg<255&&(total+=histogram[bg])<gray.length/2)bg++
 const rows:Frame[]=[]
 let first=-1,last=-1,left=320,right=0
 function finish(){
   if(first!==-1&&last-first>=2&&last-first<=100&&right-left>=9){
      const h=Math.max(22,(last-first+5)*2)
      const top=Math.max(0,Math.min(1000-h,first+last+1-h/2))
      const x=Math.max(0,Math.floor((left-4)*1000/320))
      const w=Math.min(1000,Math.ceil((right+5)*1000/320))-x
      if(y>=top-14&&y<=top+h+14)rows.push({x,y:top,w,h})
   }
   first=-1;last=-1;left=320;right=0
 }
 for(let row=0;row<500;row++){
   let start=320,end=0,count=0
   for(let col=1;col<319;col++){
     const v=gray[row*320+col]
     if((bg>=128?bg-v:v-bg)>46){
       count++;start=Math.min(start,col);end=col
     }
   }
   if(count>=3&&count<230){
     if(first===-1)first=row
     last=row;left=Math.min(left,start);right=Math.max(right,end)
   }else if(first!==-1&&row-last>=5)finish()
 }
 finish()
 return rows
}

export function localRows(canvas:HTMLCanvasElement,y:number){
 const sheet=document.createElement('canvas')
 sheet.width=320;sheet.height=500
 const ctx=sheet.getContext('2d')!
 ctx.drawImage(canvas,0,0,320,500)
 const rgba=ctx.getImageData(0,0,320,500).data,gray=new Uint8Array(320*500)
 for(let i=0;i<gray.length;i++)gray[i]=(rgba[4*i]+2*rgba[4*i+1]+rgba[4*i+2])>>2
 return paperRows(gray,y)
}
