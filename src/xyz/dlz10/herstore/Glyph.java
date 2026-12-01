package xyz.dlz10.herstore;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
/** Vector controls, never emoji or an embedded website. */
final class Glyph extends View {
 private final Paint paint=new Paint(3);private final String name;private final int color;
 Glyph(Context c,String name,int color){super(c);this.name=name;this.color=color;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
 protected void onDraw(Canvas c){super.onDraw(c);c.save();c.scale(getWidth()/24f,getHeight()/24f);paint.setColor(color);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.8f);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);
  if(name.equals("store")){c.drawRoundRect(3,4,21,21,4,4,paint);c.drawLine(3,10,21,10,paint);c.drawLine(8,4,8,10,paint);c.drawLine(16,4,16,10,paint);}
  else if(name.equals("chat")){c.drawRoundRect(3,3,21,19,6,6,paint);c.drawLine(7,8,17,8,paint);c.drawLine(7,13,14,13,paint);c.drawLine(6,19,3,22,paint);}
  else if(name.equals("person")){c.drawCircle(12,7,4,paint);c.drawArc(4,13,20,27,180,180,false,paint);}
  else if(name.equals("download")){c.drawLine(12,3,12,16,paint);c.drawLine(7,11,12,16,paint);c.drawLine(12,16,17,11,paint);c.drawLine(4,21,20,21,paint);}
  else {c.drawRoundRect(3,3,21,21,6,6,paint);c.drawLine(8,7,8,17,paint);c.drawLine(16,7,16,17,paint);c.drawLine(8,12,16,12,paint);}c.restore();
 }
}
