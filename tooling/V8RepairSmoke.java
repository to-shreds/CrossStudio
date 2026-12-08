import com.caoccao.javet.interop.V8Host;
import com.caoccao.javet.interop.V8Runtime;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * Runs the repair workshop in the embedded V8 runtime the phone uses, with the production
 * dictionary, on both reviewed stuck grids: protected squares stay, every proposal passes a
 * separate check written here, a stale step is refused, and cancellation stops the search.
 */
public final class V8RepairSmoke {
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
                {"case15", "fixtures/scenarios/repair-15.json"}, {"case21", "fixtures/scenarios/repair-21.json"}};
            for (String[] input : inputs) runtime.getGlobalObject().set(input[0], read(input[1]));
            String result = runtime.getExecutor(
                "(function(){" +
                "var call=function(x){return JSON.parse(CrosswordEngine.command(JSON.stringify(x)));};" +
                "var bans=bansText.split(/\\r?\\n/).map(function(x){return x.trim();}).filter(function(x){return /^[A-Z]+$/.test(x);});" +
                "if(!call({op:'loadDictionary',text:dictionaryText,minScore:50,banned:bans,familiarTokens:familiarTokensText,familiarExceptions:familiarExceptionsText,familiarOnly:true}).ok)throw Error('Dictionary load failed');" +
                "var out={passed:true,runtime:'Javet V8 6.0.4'};" +
                "[case15,case21].forEach(function(text,k){" +
                " var c=JSON.parse(text),rev=10+k,t=Date.now();" +
                " var s=call({op:'repairStart',revision:rev,width:c.size,height:c.size,cells:c.cells,protectedCells:c.protectedCells,minScore:50,banned:bans,familiarOnly:true,budgetMs:60000,skipAsIs:true});" +
                " if(call({op:'repairStep',revision:rev-1,budgetMs:5}).stale!==true)throw Error('A stale step was not refused');" +
                " while(s.searching&&Date.now()-t<90000)s=call({op:'repairStep',revision:rev,budgetMs:18});" +
                " if(s.state!=='complete'||!s.proposals.length)throw Error(c.size+': no repair '+s.state+' '+JSON.stringify(s.diagnostics));" +
                " s.proposals.forEach(function(p){" +
                "  c.protectedCells.forEach(function(i){if(p.solution[i]!==c.cells[i])throw Error('Protected square changed: '+i);});" +
                "  for(var i=0;i<c.cells.length;i++){var was=c.cells[i];" +
                "   if(was==='.'){if(p.solution[i]!=='.')throw Error('Block moved');continue;}" +
                "   if(!/^[A-Z]$/.test(p.solution[i]))throw Error('Square left empty');" +
                "   if(was!==' '&&p.changedCells.indexOf(i)<0&&p.solution[i]!==was)throw Error('Unlisted typed letter changed: '+i);}" +
                " });" +
                " var best=s.proposals[0];" +
                " if(best.disruption.letters!==1||best.changedCells[0]!==c.wrongCell)throw Error(c.size+': least disruptive repair should change only the wrong letter');" +
                " out['repair'+c.size+'Ms']=Date.now()-t;out['proposals'+c.size]=s.proposals.length;out['singlesTried'+c.size]=s.tried.singles+' of '+s.tried.totalSingles;" +
                "});" +
                "var c=JSON.parse(case21);" +
                "call({op:'repairStart',revision:20,width:21,height:21,cells:c.cells,protectedCells:c.protectedCells,minScore:50,banned:bans,familiarOnly:true,budgetMs:60000,skipAsIs:true});" +
                "call({op:'repairStep',revision:20,budgetMs:10});" +
                "var t=Date.now(),x=call({op:'repairCancel',revision:20});out.cancelMs=Date.now()-t;" +
                "if(x.state!=='cancelled'||x.searching)throw Error('Cancellation failed');" +
                "var after=call({op:'repairStep',revision:20,budgetMs:10});if(after.tried.attempts!==x.tried.attempts)throw Error('Work continued after cancellation');" +
                "var fresh=call({op:'start',revision:21,width:21,height:21,cells:c.cells,minScore:50,banned:bans,familiarOnly:true});" +
                "if(fresh.state!=='impossible')throw Error('Ordinary search did not resume after repair');" +
                "return JSON.stringify(out);" +
                "})()"
            ).executeString();
            System.out.println(result);
        }
    }
}
