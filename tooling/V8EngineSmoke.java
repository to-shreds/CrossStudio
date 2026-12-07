import com.caoccao.javet.interop.V8Host;
import com.caoccao.javet.interop.V8Runtime;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** Executes the actual bundled crossword engine in the embedded V8 runtime. */
public final class V8EngineSmoke {
    public static void main(String[] args) throws Exception {
        System.setProperty("javet.lib.loading.type", "custom");
        System.setProperty("javet.lib.loading.path", new java.io.File(".build-tools/javet-host").getAbsolutePath());
        String engine = args.length > 0 ? args[0] : "engine/dist/crossword-engine.js";
        try (V8Runtime runtime = V8Host.getV8Instance().createV8Runtime()) {
            runtime.getExecutor(new String(Files.readAllBytes(Paths.get(engine)), StandardCharsets.UTF_8)).executeVoid();
            String result = runtime.getExecutor(
                "(function(){" +
                "var call=function(x){return JSON.parse(CrosswordEngine.command(JSON.stringify(x)));};" +
                "var loaded=call({op:'loadDictionary',text:'SIR;50\\nORE;50\\nNAP;50\\nSON;50\\nIRA;50\\nREP;50\\n'});" +
                "if(!loaded.ok)throw Error('Dictionary load failed');" +
                "var s=call({op:'start',revision:1,width:3,height:3,cells:['S',' ','R',' ',' ',' ',' ',' ',' ']});" +
                "var deadline=Date.now()+5000;while(s.searching&&Date.now()<deadline)s=call({op:'step',revision:1,budgetMs:10});" +
                "if(!s.solution||!s.validation.valid)throw Error('No verified completion: '+JSON.stringify(s));" +
                "if(s.solution[0]!=='S'||s.solution[2]!=='R')throw Error('Manual letters changed');" +
                "var grid=s.solution.join('');" +
                "var bad=call({op:'start',revision:2,width:3,height:3,cells:['Z','Z',' ',' ',' ',' ',' ',' ',' ']});" +
                "if(bad.state!=='impossible'||bad.solution!==null)throw Error('Contradiction not detected');" +
                "var stale=call({op:'step',revision:1,budgetMs:10});" +
                "if(!stale.stale||stale.revision!==2)throw Error('Stale search accepted');" +
                "return JSON.stringify({passed:true,runtime:'Javet V8 6.0.4',filled:grid,manualPreserved:true,contradictionDetected:true,staleRejected:true});" +
                "})()"
            ).executeString();
            System.out.println(result);
        }
    }
}
