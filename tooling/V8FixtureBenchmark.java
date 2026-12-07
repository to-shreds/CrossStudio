import com.caoccao.javet.interop.V8Host;
import com.caoccao.javet.interop.V8Runtime;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** Host integration benchmark for the exact embedded V8 API used on Android. */
public final class V8FixtureBenchmark {
    private static String read(String path) throws Exception {
        return new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8);
    }

    public static void main(String[] args) throws Exception {
        System.setProperty("javet.lib.loading.type", "custom");
        System.setProperty("javet.lib.loading.path", new java.io.File(".build-tools/javet-host").getAbsolutePath());
        if (args.length == 0) throw new IllegalArgumentException("Supply one or more fixture JSON paths");
        try (V8Runtime runtime = V8Host.getV8Instance().createV8Runtime()) {
            runtime.getExecutor(read("engine/dist/crossword-engine.js")).executeVoid();
            runtime.getGlobalObject().set("dictionaryText", read("data/wordlist.txt"));
            runtime.getGlobalObject().set("bansText", read("data/default-exclusions.txt"));
            runtime.getGlobalObject().set("familiarTokensText", read("data/familiar-tokens.txt"));
            runtime.getGlobalObject().set("familiarExceptionsText", read("data/familiar-exceptions.txt"));
            String limit = System.getenv("CROSSWORD_BENCHMARK_MS");
            int budget = limit == null ? 60000 : Integer.parseInt(limit);
            String seed = System.getenv("CROSSWORD_BENCHMARK_SEED");
            int chosenSeed = seed == null ? 1 : Integer.parseInt(seed);
            runtime.getExecutor("var searchBudget=" + budget + ";var benchmarkSeed=" + chosenSeed + ";var bans=bansText.split(/\\r?\\n/).map(function(x){return x.trim();}).filter(function(x){return /^[A-Z]+$/.test(x);});var call=function(x){return JSON.parse(CrosswordEngine.command(JSON.stringify(x)));};var dictionaryStart=Date.now();var loaded=call({op:'loadDictionary',text:dictionaryText,minScore:50,banned:bans,familiarTokens:familiarTokensText,familiarExceptions:familiarExceptionsText,familiarOnly:true});var dictionaryMs=Date.now()-dictionaryStart;if(!loaded.ok)throw Error('Dictionary load failed');dictionaryText=null;").executeVoid();
            for (String fixture : args) {
                runtime.getGlobalObject().set("fixtureText", read(fixture));
                String result = runtime.getExecutor(
                    "(function(){var f=JSON.parse(fixtureText);var begin=Date.now();var s=call({op:'start',revision:1,width:f.width,height:f.height,cells:f.cells,minScore:50,banned:bans,seed:benchmarkSeed,familiarOnly:true});" +
                    "var maxStep=0;var calls=0;while(!s.solution&&s.searching&&Date.now()-begin<searchBudget){var a=Date.now();s=call({op:'step',revision:1,budgetMs:20});maxStep=Math.max(maxStep,Date.now()-a);calls++;}" +
                    "var result={fixture:f.id,runtime:'Javet 6.0.4 / V8 15.8.62.52',dictionaryMs:dictionaryMs,dictionary:loaded,banned:bans.length,familiarOnly:true,seed:benchmarkSeed,budgetMs:searchBudget,elapsedMs:Date.now()-begin,maxStepMs:maxStep,calls:calls,state:s.state,validation:s.validation,solution:s.solution};call({op:'cancel',revision:1});return JSON.stringify(result);})()"
                ).executeString();
                System.out.println(result);
            }
        }
    }
}
