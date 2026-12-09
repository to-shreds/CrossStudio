// Repro: repeated-word classifier misclassifications on the shipped dictionary and quality inputs.
// Each line: pair, what the classifier reports (kind:key(reason) or "-" for nothing), each answer's keys.
import {engine} from './lib.mjs';
const call=engine();
const kinds=words=>{const r=call({op:'wordFamilies',words});if(!r.ok)return 'ERR '+r.error;return r.families.map(f=>f.kind+':'+f.key+'('+f.reason+')').join(' ')||'-';};
const keys=w=>{const k=call({op:'wordFamilies',words:[w]}).keys[0];return w+'{'+k.strict.join(',')+(k.advisory.length?' ~'+k.advisory.join(','):'')+'}';};
const cur=w=>call({op:'eligibility',words:[w],banned:[],profile:'curated'}).words[0].eligible;
const sets={
'A. FALSE NEGATIVES: plain inflections not reported as strict (most not reported at all)':[
 ['CHANGE','CHANGED'],['CHANGE','CHANGING'],['SERVE','SERVED'],['SERVE','SERVING'],['PLEASE','PLEASED'],['WASTE','WASTED'],['TYPE','TYPING'],['CURSE','CURSED'],
 ['WIN','WINNING'],['PUT','PUTTING'],['SET','SETTING'],['LET','LETTING'],['SHIP','SHIPPED'],['SHOP','SHOPPING'],['STEP','STEPPED'],['STAR','STARRED'],['JET','JETTED'],['ROB','ROBBED'],['TIP','TIPPED'],['DIG','DIGGING'],
 ['PASS','PASSES'],['MASS','MASSES'],['CROSS','CROSSES'],['TOUCH','TOUCHES'],['FIX','FIXES'],['ASH','ASHES'],['CARRY','CARRIES'],['CRY','CRIES'],['ALLY','ALLIES'],['HONOR','HONORED'],
 ['SPRING','SPRINGS'],['STRING','STRINGS'],['SPEED','SPEEDS'],['BREED','BREEDS'],['LENS','LENSES'],['MEETING','MEETINGS'],['ENDING','ENDINGS'],['RATING','RATINGS'],['SAVING','SAVINGS'],['FEELING','FEELINGS'],['INNING','INNINGS'],['WEDDING','WEDDINGS'],
 ['USE','USED'],['USE','USING'],['ICE','ICED'],['ICE','ICING'],['AGE','AGED'],['APE','APED'],['ACE','ACED'],['OWE','OWED'],['EKE','EKED'],['AWE','AWED'],['EYE','EYED'],['AXE','AXED'],['TIE','TIED'],['DIE','DIED'],['SUE','SUED'],['DYE','DYED'],
 ['HERO','HEROES'],['TOMATO','TOMATOES'],['ECHO','ECHOES'],['POTATO','POTATOES'],['VETO','VETOES'],['MENU','MENUS'],['TAXI','TAXIS'],['SKI','SKIS'],['EMU','EMUS'],['ALIBI','ALIBIS'],['SARI','SARIS'],['GURU','GURUS'],['SKI','SKIED']],
'B. FALSE POSITIVES: unrelated answers reported as a strict repeat ("forms")':[
 ['ARE','ARES'],['MAR','MARS'],['ALA','ALAS'],['TAO','TAOS'],['AMO','AMOS'],['ENO','ENOS'],['LEN','LENS'],['IDE','IDES'],['AVE','AVES'],['LAO','LAOS'],['CHAO','CHAOS'],['VEGA','VEGAS'],['TRAN','TRANS'],['TORRE','TORRES'],
 ['INN','INNING'],['HERR','HERRING'],['AWN','AWNING'],['TIDE','TIDING'],['PEKE','PEKING'],['TWEE','TWEED'],['WICK','WICKED'],['RUG','RUGGED'],['SACRE','SACRED'],['SKY','SKIED'],
 ['CHANG','CHANGED'],['PASSE','PASSES'],['ASHE','ASHES'],['STARR','STARRED'],['PENN','PENNED'],['MANN','MANNED'],['KIDD','KIDDING'],['SHOPPE','SHOPPING'],['STEPPE','STEPPED'],['TOUCHE','TOUCHES'],['CARRIE','CARRIES'],['ALLIE','ALLIES'],['HONORE','HONORED'],['RANG','RANGING'],['PLEAS','PLEASED'],['SERV','SERVED']],
'C. FALSE POSITIVES: wrong split of a run-together answer makes a strict key':[
 ['BUYSIN','EATSIN'],['FITSIN','SIN'],['AIMSAT','EATSAT'],['AIMSAT','SAT'],['ADDSON','SON'],['BETSON','HITSON'],['ACESIT','SIT'],['ITSHOT','SHOT'],['ADSPOT','POT'],['AMPSUP','MPS'],['GAPEAT','EAT'],['MRSHOW','MRS'],['INNOUT','INN'],
 ['PEEPER','PEE'],['SEEDER','SEE'],['ETCHER','ETC'],['RIPEST','RIP'],['PALEST','PAL'],['SANEST','SAN'],['PARSEC','PAR'],['POTAGE','AGE'],['NOTATE','ATE'],['APPALL','APP'],['PROSIT','SIT'],['LITCHI','LIT'],['DECLAW','LAW'],['REPAVE','AVE'],['MENSAN','MEN'],['CAMISA','CAM'],
 ['LEGIT','LEG'],['PUTIN','PUT'],['EATON','EAT'],['RECREATION','CREATION']],
'D. FALSE NEGATIVES that mirror C and closed compounds (the real shared word is missed)':[
 ['ITSHOT','HOT'],['ADSPOT','SPOT'],['AMPSUP','AMP'],['GAPEAT','GAPE'],['SEEDER','SEED'],['ETCHER','ETCH'],['RIPEST','RIPE'],['PALEST','PALE'],['DECLAW','CLAW'],['REPAVE','PAVE'],['BUYSIN','BUYS'],['AIMSAT','AIMS'],
 ['HALFTIME','BEDTIME'],['SHOWTIME','LUNCHTIME'],['NIGHTCLUB','MIDNIGHT'],['DAYCARE','BIRTHDAY'],['BEDROOM','BATHROOM'],['BASEBALL','FOOTBALL'],['SNOWMAN','SNOWBALL'],['SUN','SUNSET'],['RAIN','RAINCOAT'],['SOMETHING','ANYTHING'],['SOMEONE','ANYONE'],['IDO','IDOIDO'],['SNOWMAN','SNOWMEN'],['WOMAN','WOMEN'],['MAN','MEN']],
'E. for comparison: what does work':[['HALFTIME','SHOWTIME'],['NIGHTCLUB','NIGHT'],['DAYCARE','DAY'],['DOG','DOGHOUSE'],['RUN','RUNNING'],['STOP','STOPPED'],['TRY','TRIED'],['BOX','BOXES']]
};
for(const [name,pairs] of Object.entries(sets)){
  console.log('\n=== '+name);
  for(const p of pairs)console.log((p.join('/')).padEnd(22),kinds(p).padEnd(30),keys(p[0]),keys(p[1]),p.every(cur)?'':'[outside Curated: '+p.filter(w=>!cur(w)).join(',')+']');
}
