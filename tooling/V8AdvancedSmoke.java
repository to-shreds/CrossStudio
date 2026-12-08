import com.caoccao.javet.interop.V8Host;
import com.caoccao.javet.interop.V8Runtime;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * Runs Advanced fill and personal ratings in the embedded V8 runtime the phone uses, with the
 * production dictionary, the same lazy loadQuality call EngineController makes, and a real grid.
 */
public final class V8AdvancedSmoke {
    private static String read(String path) throws Exception {
        return new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8);
    }

    public static void main(String[] args) throws Exception {
        System.setProperty("javet.lib.loading.type", "custom");
        System.setProperty("javet.lib.loading.path", new java.io.File(".build-tools/javet-host").getAbsolutePath());
        try (V8Runtime runtime = V8Host.getV8Instance().createV8Runtime()) {
            runtime.getExecutor(read("engine/dist/crossword-engine.js")).executeVoid();
            String[][] inputs = {{"dictionaryText", "data/wordlist.txt"}, {"bansText", "data/default-exclusions.txt"},
                {"familiarTokensText", "data/familiar-tokens.txt"}, {"familiarExceptionsText", "data/familiar-exceptions.txt"},
                {"qualityTokensText", "data/quality-tokens.txt"}, {"phraseLemmasText", "data/phrase-lemmas.txt"},
                {"correctionsText", "data/score-corrections.txt"}, {"fixtureText", "fixtures/benchmarks/daily15-reviewed.json"}};
            for (String[] input : inputs) runtime.getGlobalObject().set(input[0], read(input[1]));
            String result = runtime.getExecutor(
                "(function(){" +
                "var call=function(x){return JSON.parse(CrosswordEngine.command(JSON.stringify(x)));};" +
                "var bans=bansText.split(/\\r?\\n/).map(function(x){return x.trim();}).filter(function(x){return /^[A-Z]+$/.test(x);});" +
                "var loaded=call({op:'loadDictionary',text:dictionaryText,minScore:50,banned:bans,familiarTokens:familiarTokensText,familiarExceptions:familiarExceptionsText,familiarOnly:true});" +
                "if(!loaded.ok)throw Error('Dictionary load failed');" +
                "var started=Date.now();" +
                "var quality=call({op:'loadQuality',qualityTokens:qualityTokensText,phraseLemmas:phraseLemmasText,scoreCorrections:correctionsText,familiarTokens:familiarTokensText,familiarExceptions:familiarExceptionsText});" +
                "var qualityLoadMs=Date.now()-started;" +
                "if(!quality.ok||quality.corrections!==214)throw Error('Quality load failed: '+JSON.stringify(quality));" +
                "var cells=JSON.parse(fixtureText).cells;" +
                "function run(revision,extra){var t=Date.now();var s=call(Object.assign({op:'start',revision:revision,width:15,height:15,cells:cells,minScore:50,banned:bans,familiarOnly:true,seed:7},extra));" +
                "while(s.searching&&!s.solution&&Date.now()-t<30000)s=call({op:'step',revision:revision,budgetMs:18});" +
                "if(!s.solution||!s.validation||!s.validation.valid)throw Error('No verified completion: '+s.state);return {s:s,ms:Date.now()-t};}" +
                "var adv=run(1,{advanced:true});" +
                "if(adv.s.advanced!==true||typeof adv.s.validation.averageQuality!=='number')throw Error('Advanced snapshot incomplete');" +
                "var row=adv.s.solution.slice(0,15),end=row.indexOf('.'),word=row.slice(0,end<0?15:end).join('');" +
                "var rated=run(2,{advanced:true,ratings:{preferred:[],discouraged:[word]}});" +
                "if(rated.s.validation.discouragedAnswers!==0)throw Error('A Discouraged answer was used although a cold grid has alternatives');" +
                "var std=run(3,{});" +
                "if('advanced' in std.s||'averageQuality' in std.s.validation)throw Error('Standard carried Advanced fields');" +
                "return JSON.stringify({passed:true,runtime:'Javet V8 6.0.4',qualityLoadMs:qualityLoadMs,familiarCorrections:quality.familiarCorrections," +
                "advancedFirstFillMs:adv.ms,averageQuality:adv.s.validation.averageQuality,minQuality:adv.s.validation.minQuality," +
                "discouragedRunAnswers:rated.s.validation.discouragedAnswers,standardFirstFillMs:std.ms});" +
                "})()"
            ).executeString();
            System.out.println(result);
        }
    }
}
