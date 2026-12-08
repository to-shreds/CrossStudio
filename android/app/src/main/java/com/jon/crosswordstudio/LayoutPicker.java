package com.jon.crosswordstudio;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;

/** Original preset gallery with metrics, visual previews, and explicit filtering. */
public final class LayoutPicker extends LinearLayout {
    public interface Host { void chosen(JSONObject template); void blank(int size); void back(); }
    private final JSONArray catalog; private final Host host;
    private final LinearLayout results; private final EditText minWords, maxWords, maxBlocks;
    private final TextView count; private int size;
    public LayoutPicker(Context context, JSONArray catalog, int initialSize, Host host) {
        super(context); this.catalog=catalog;this.host=host;size=initialSize;setOrientation(VERTICAL);setPadding(dp(10),dp(6),dp(10),dp(6));setBackgroundColor(0xfff4f5f1);setFitsSystemWindows(true);
        LinearLayout header=row();header.addView(button("‹ Grid",()->host.back()),new LayoutParams(dp(75),dp(42)));TextView title=text("Choose a layout",20);header.addView(title,new LayoutParams(0,-2,1));addView(header);
        LinearLayout sizes=row();sizes.addView(button("15 × 15",()->{size=15;defaults();render();}),new LayoutParams(0,dp(44),1));sizes.addView(button("21 × 21",()->{size=21;defaults();render();}),new LayoutParams(0,dp(44),1));addView(sizes);
        addView(text("Filter by total words and black squares. Selecting a preset creates a new puzzle and keeps your existing work saved.",13));
        LinearLayout fields=row();minWords=field("Min words");maxWords=field("Max words");maxBlocks=field("Max blocks");fields.addView(minWords,new LayoutParams(0,dp(50),1));fields.addView(maxWords,new LayoutParams(0,dp(50),1));fields.addView(maxBlocks,new LayoutParams(0,dp(50),1));addView(fields);
        LinearLayout actions=row();actions.addView(button("Apply filters",()->render()),new LayoutParams(0,dp(42),1));actions.addView(button("Blank grid",()->host.blank(size)),new LayoutParams(0,dp(42),1));addView(actions);
        count=text("",13);addView(count);ScrollView scroll=new ScrollView(context);results=new LinearLayout(context);results.setOrientation(VERTICAL);scroll.addView(results);addView(scroll,new LayoutParams(-1,0,1));defaults();render();
    }
    private void defaults(){minWords.setText("");maxWords.setText("");maxBlocks.setText("");}
    private int number(EditText field,int fallback){String s=field.getText().toString().trim();return s.isEmpty()?fallback:Integer.parseInt(s);}
    private void render(){
        int lo,hi,blocks;try{lo=number(minWords,0);hi=number(maxWords,300);blocks=number(maxBlocks,441);if(lo>hi)throw new IllegalArgumentException();}catch(Exception error){Toast.makeText(getContext(),"Enter valid counts; minimum words must not exceed maximum.",Toast.LENGTH_LONG).show();return;}
        results.removeAllViews();int shown=0;
        for(int i=0;i<catalog.length();i++){
            JSONObject t=catalog.optJSONObject(i);if(t==null||t.optInt("size",t.optInt("width"))!=size)continue;
            JSONObject m=t.optJSONObject("metrics");if(m==null)continue;int words=m.optInt("wordCount"),black=m.optInt("blocks");if(words<lo||words>hi||black>blocks)continue;shown++;
            LinearLayout card=row();card.setPadding(dp(4),dp(8),dp(4),dp(8));card.addView(new Preview(getContext(),t.optJSONArray("rows")),new LayoutParams(dp(108),dp(108)));
            LinearLayout details=new LinearLayout(getContext());details.setOrientation(VERTICAL);details.setPadding(dp(10),0,0,0);details.addView(text(t.optString("name","Layout"),16));details.addView(text(words+" words · "+black+" black squares\nLongest answer: "+m.optInt("maxLength")+" squares",13));if(size==21 && words>140)details.addView(text("Above the usual NYT Sunday limit of 140",12));details.addView(text(t.optBoolean("fillVerified")?"Includes a checked starter fill":"Fill checked after you choose it",12));details.addView(button("Use this layout",()->host.chosen(t)),new LayoutParams(-1,dp(40)));card.addView(details,new LayoutParams(0,-2,1));results.addView(card);
        }
        count.setText(shown+" layouts · "+size+" × "+size+" · rotational symmetry · minimum 3 squares per word");
        if(shown==0)results.addView(text("No preset matches these counts. Widen the filters or design a blank grid.",15));
    }
    static final class Preview extends View{
        final JSONArray rows;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);Preview(Context c,JSONArray rows){super(c);this.rows=rows;}
        @Override protected void onDraw(Canvas c){if(rows==null||rows.length()==0)return;float side=Math.min(getWidth(),getHeight()),unit=side/rows.length();for(int y=0;y<rows.length();y++){String row=rows.optString(y);for(int x=0;x<row.length();x++){p.setColor(row.charAt(x)=='#'?0xff132d32:Color.WHITE);c.drawRect(x*unit,y*unit,(x+1)*unit,(y+1)*unit,p);}}p.setColor(0xff73817e);p.setStrokeWidth(1);for(int i=0;i<=rows.length();i++){c.drawLine(i*unit,0,i*unit,side,p);c.drawLine(0,i*unit,side,i*unit,p);}}
    }
    private EditText field(String hint){EditText v=new EditText(getContext());v.setHint(hint);v.setTextSize(13);v.setSingleLine(true);v.setInputType(InputType.TYPE_CLASS_NUMBER);return v;}
    private TextView text(String s,int n){TextView v=new TextView(getContext());v.setText(s);v.setTextSize(n);v.setTextColor(0xff132d32);v.setPadding(0,dp(3),0,dp(3));return v;}
    private Button button(String s,Runnable r){Button b=new Button(getContext());b.setText(s);b.setTextSize(13);b.setAllCaps(false);b.setPadding(dp(3),0,dp(3),0);b.setMinWidth(0);b.setMinimumWidth(0);b.setOnClickListener(v->r.run());return b;}
    private LinearLayout row(){LinearLayout r=new LinearLayout(getContext());r.setOrientation(HORIZONTAL);r.setGravity(Gravity.CENTER_VERTICAL);return r;}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
}
