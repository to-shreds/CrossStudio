package com.jon.crosswordstudio.runtimesmoke;
import android.app.Activity;
import android.os.Bundle;
import android.widget.TextView;
import android.util.Log;
import com.caoccao.javet.interop.V8Host;
import com.caoccao.javet.interop.V8Runtime;
public class MainActivity extends Activity {
  public void onCreate(Bundle b) {
    super.onCreate(b);
    TextView text=new TextView(this);
    text.setText("Starting native V8 runtime");
    setContentView(text);
    new Thread(() -> {
      String message;
      try(V8Runtime v=V8Host.getV8Instance().createV8Runtime()) {
        message="PASS " + v.getExecutor("JSON.stringify({sum:21+21,bits:new Uint32Array([0xffffffff])[0],map:new Map([[1,2]]).get(1)})").executeString();
      }catch(Throwable t) { message="FAIL " + Log.getStackTraceString(t); }
      final String result=message;
      Log.i("CrosswordV8Smoke",result);
      runOnUiThread(() -> text.setText(result));
    },"V8-smoke").start();
  }
}
