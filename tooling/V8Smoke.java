import com.caoccao.javet.interop.V8Host;
import com.caoccao.javet.interop.V8Runtime;
public class V8Smoke {
  public static void main(String[] args) throws Exception {
        System.setProperty("javet.lib.loading.type", "custom");
        System.setProperty("javet.lib.loading.path", new java.io.File(".build-tools/javet-host").getAbsolutePath());
    try (V8Runtime v8=V8Host.getV8Instance().createV8Runtime()) {
      String actual=v8.getExecutor("JSON.stringify({sum: 21+21, bits: new Uint32Array([0xffffffff])[0], map: new Map([[1, 2]]).get(1)})").executeString();
      if (!actual.equals("{\"sum\":42,\"bits\":4294967295,\"map\":2}")) throw new AssertionError(actual);
      System.out.println("Javet V8 host smoke passed: " + actual);
    }
  }
}
