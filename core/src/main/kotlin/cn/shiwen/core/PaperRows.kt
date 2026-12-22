package cn.shiwen.core

// Same horizontal projection and refusal thresholds as the browser.
object PaperRows{
 fun find(gray:IntArray,y:Int):List<InkArea>{
   if(gray.size!=320*500||y !in 0..1000)return emptyList()
   val histogram=IntArray(256)
   gray.forEach{histogram[it.coerceIn(0,255)]++}
   var bg=0
   var total=0
   while(bg<255){ total+=histogram[bg];if(total>=gray.size/2)break;bg++ }
   val rows=mutableListOf<InkArea>()
   var first=-1;var last=-1;var left=320;var right=0
   fun finish(){
     if(first!=-1 && last-first in 2..100 && right-left>=9){
        val h=maxOf(22,(last-first+5)*2)
        val top=(first+last+1-h/2).coerceIn(0,1000-h)
        val x=maxOf(0,(left-4)*1000/320)
        val w=minOf(1000,((right+5)*1000+319)/320)-x
        if(y in top-14..top+h+14)rows.add(InkArea(x,top,w,h))
     }
     first=-1;last=-1;left=320;right=0
   }
   for(row in 0 until 500){
      var start=320;var end=0;var count=0
      for(col in 1 until 319){
          val v=gray[row*320+col]
          if((if(bg>=128)bg-v else v-bg)>46){
             count++;start=minOf(start,col);end=col
          }
      }
      if(count in 3 until 230){
         if(first==-1)first=row
         last=row;left=minOf(left,start);right=maxOf(right,end)
      }else if(first!=-1 && row-last>=5)finish()
   }
   finish()
   return rows
 }
}
