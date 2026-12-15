package io.github.baixhe.tryon;

import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    final ExecutorService worker = Executors.newSingleThreadExecutor();
    boolean night;
    Board board;
    Button garment, save, reset;
    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    void message(String s) { Toast.makeText(this,s,Toast.LENGTH_SHORT).show(); }
    Button button(LinearLayout row,String name,Runnable action) {
        Button b = new Button(this);
        b.setText(name);
        android.graphics.drawable.GradientDrawable pill=new android.graphics.drawable.GradientDrawable();
        pill.setCornerRadius(dp(24));
        pill.setColor(night?0xff222222:0xffeeeeee);
        b.setBackground(pill);
        b.setTextColor(night?Color.WHITE:Color.BLACK);
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(0,dp(48),1);
        size.setMargins(dp(4),dp(5),dp(4),dp(5));
        row.addView(b,size);
        return b;
    }
    @Override public void onCreate(Bundle state) {
        LiteKt.applyLite(this);
        night=LiteKt.darkUi(this);
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(night?Color.BLACK:Color.WHITE);
        root.setOnApplyWindowInsetsListener((v,i)->{
            v.setPadding(dp(16)+i.getSystemWindowInsetLeft(),dp(12)+i.getSystemWindowInsetTop(),
                    dp(16)+i.getSystemWindowInsetRight(),dp(12)+i.getSystemWindowInsetBottom());
            return i;
        });
        TextView title = new TextView(this);
        title.setText("手动叠图");
        title.setTextSize(25);
        title.setTypeface(Typeface.SANS_SERIF,Typeface.BOLD);
        title.setTextColor(night?Color.WHITE:Color.BLACK);
        root.addView(title);
        TextView hint = new TextView(this);
        hint.setText("建议使用透明背景衣服图 · 单指移动，双指缩放");
        hint.setPadding(0,dp(8),0,dp(14));
        root.addView(hint);
        board = new Board();
        root.addView(board,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout top = new LinearLayout(this), bottom = new LinearLayout(this);
        root.addView(top);
        root.addView(bottom);
        button(top,"① 选择人像",()->pick(1));
        garment = button(top,"② 选择衣服",()->pick(2));
        reset = button(bottom,"居中复位",board::center);
        save = button(bottom,"保存到相册",this::export);
        garment.setEnabled(false);
        reset.setEnabled(false);
        save.setEnabled(false);
        setContentView(root);
    }
    void pick(int code) {
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),code);
    }
    @Override protected void onActivityResult(int code,int result,Intent data) {
        super.onActivityResult(code,result,data);
        if(result!=RESULT_OK || data==null || data.getData()==null) return;
        Uri uri = data.getData();
        worker.execute(()->{
            try {
                Bitmap bm = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(),uri),
                        (decoder,info,src)->{
                            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                            int w=info.getSize().getWidth(), h=info.getSize().getHeight();
                            float s=Math.min(1f,2048f/Math.max(w,h));
                            decoder.setTargetSize(Math.max(1,Math.round(w*s)),Math.max(1,Math.round(h*s)));
                        });
                runOnUiThread(()->{
                    if(code==1) board.photo=bm;
                    else board.cloth=bm;
                    garment.setEnabled(board.photo!=null);
                    boolean ready=board.photo!=null && board.cloth!=null;
                    save.setEnabled(ready);
                    reset.setEnabled(ready);
                    board.center();
                });
            } catch(Exception e) { runOnUiThread(()->message("无法读取，请换一张图片")); }
        });
    }
    void export() {
        Bitmap photo=board.photo, cloth=board.cloth;
        RectF target=board.target();
        save.setEnabled(false);
        worker.execute(()->{
            ContentResolver resolver=getContentResolver();
            Uri out=null;
            try {
                Bitmap merged=photo.copy(Bitmap.Config.ARGB_8888,true);
                new Canvas(merged).drawBitmap(cloth,null,target,new Paint(Paint.FILTER_BITMAP_FLAG));
                ContentValues values=new ContentValues();
                values.put(MediaStore.Images.Media.DISPLAY_NAME,"TryOn-"+System.currentTimeMillis()+".jpg");
                values.put(MediaStore.Images.Media.MIME_TYPE,"image/jpeg");
                values.put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/TryOn");
                values.put(MediaStore.Images.Media.IS_PENDING,1);
                out=resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);
                if(out==null) throw new IOException();
                try(OutputStream stream=resolver.openOutputStream(out)) {
                    if(stream==null || !merged.compress(Bitmap.CompressFormat.JPEG,94,stream)) throw new IOException();
                }
                values.clear();
                values.put(MediaStore.Images.Media.IS_PENDING,0);
                if(resolver.update(out,values,null,null)==0) throw new IOException();
                runOnUiThread(()->message("已保存到 Pictures/TryOn"));
            } catch(Exception e) {
                if(out!=null) try { resolver.delete(out,null,null); } catch(RuntimeException ignored) {}
                runOnUiThread(()->message("保存失败，请检查剩余空间"));
            } finally { runOnUiThread(()->save.setEnabled(true)); }
        });
    }
    @Override protected void onDestroy() { worker.shutdown(); super.onDestroy(); }

    class Board extends View {
        Bitmap photo,cloth;
        float x,y,width,fit=1,lastX,lastY;
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        final ScaleGestureDetector pinch;
        Board() {
            super(MainActivity.this);
            setBackgroundColor(night?0xff181818:0xfff4f4f4);
            paint.setTextSize(dp(16));
            paint.setColor(night?0xffbbbbbb:0xff555555);
            paint.setTextAlign(Paint.Align.CENTER);
            pinch=new ScaleGestureDetector(getContext(),new ScaleGestureDetector.SimpleOnScaleGestureListener(){
                @Override public boolean onScale(ScaleGestureDetector d) {
                    width=Math.max(photo.getWidth()*.05f,Math.min(photo.getWidth()*2f,width*d.getScaleFactor()));
                    invalidate();
                    return true;
                }
            });
        }
        void center() {
            if(photo==null) return;
            x=photo.getWidth()*.5f;
            y=photo.getHeight()*.45f;
            width=photo.getWidth()*.55f;
            invalidate();
        }
        RectF target() {
            float h=width*cloth.getHeight()/cloth.getWidth();
            return new RectF(x-width/2,y-h/2,x+width/2,y+h/2);
        }
        @Override protected void onDraw(Canvas c) {
            if(photo==null) {
                c.drawText("选择一张正面照开始试衣",getWidth()/2f,getHeight()/2f,paint);
                return;
            }
            int w=photo.getWidth(),h=photo.getHeight();
            fit=Math.min(getWidth()/(float)w,getHeight()/(float)h);
            c.save();
            c.translate((getWidth()-w*fit)/2,(getHeight()-h*fit)/2);
            c.scale(fit,fit);
            c.clipRect(0,0,w,h);
            c.drawBitmap(photo,null,new RectF(0,0,w,h),paint);
            if(cloth!=null) c.drawBitmap(cloth,null,target(),paint);
            c.restore();
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if(cloth==null || photo==null) return false;
            pinch.onTouchEvent(e);
            int p=e.getActionMasked()==MotionEvent.ACTION_POINTER_UP && e.getActionIndex()==0 ? 1:0;
            float a=e.getX(p),b=e.getY(p);
            if(e.getActionMasked()==MotionEvent.ACTION_MOVE && e.getPointerCount()==1 && !pinch.isInProgress()) {
                x=Math.max(0,Math.min(photo.getWidth(),x+(a-lastX)/fit));
                y=Math.max(0,Math.min(photo.getHeight(),y+(b-lastY)/fit));
                invalidate();
            }
            lastX=a; lastY=b;
            return true;
        }
    }
}
