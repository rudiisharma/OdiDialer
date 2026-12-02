package com.odilia.dialer;
import android.Manifest;import android.app.*;import android.app.role.RoleManager;import android.content.*;import android.content.pm.PackageManager;import android.graphics.Color;import android.net.Uri;import android.os.*;import android.telecom.*;import android.text.InputType;import android.view.*;import android.widget.*;import org.json.*;
public class MainActivity extends Activity {
 final int blue=Color.rgb(21,91,206),navy=Color.rgb(20,39,67); LinearLayout root;TextView notice;boolean busy=false;String dialNumber=null;Handler handler=new Handler(Looper.getMainLooper());boolean foreground=false,auxBusy=false,needsReload=false,stateUnconfirmed=false;int delaySeconds=10;String auxReason="";long auxBaseSeconds=0,auxClock=0;TextView autoStatus;Button autoButton;JSONObject nextLead;long snapshot=0;final Runnable countdown=()->tick();final Runnable refreshLoop=new Runnable(){public void run(){if(!busy&&!auxBusy&&dialNumber==null&&!Api.prefs(MainActivity.this).getString("uid","").isEmpty())load();handler.postDelayed(this,30000);}};
 @Override public void onCreate(Bundle b){super.onCreate(b);getWindow().setStatusBarColor(navy);getWindow().setNavigationBarColor(navy);readIntent(getIntent());}
 @Override public void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);readIntent(i);if(dialNumber!=null)manual();}
 void readIntent(Intent i){if(Intent.ACTION_DIAL.equals(i.getAction())){AutoSession.stop();dialNumber=i.getData()==null?"":i.getData().getSchemeSpecificPart();}}
 @Override public void onResume(){super.onResume();foreground=true;if(dialNumber!=null)manual();else if(Api.prefs(this).getString("uid","").isEmpty())login();else load();handler.removeCallbacks(refreshLoop);handler.postDelayed(refreshLoop,30000);}
 @Override public void onPause(){foreground=false;handler.removeCallbacks(refreshLoop);handler.removeCallbacks(countdown);if(DialService.current()==null&&!Attempt.read(this).has("event"))AutoSession.stop();super.onPause();}
 int dp(int n){return (int)(getResources().getDisplayMetrics().density*n+.5f);}
 void base(String headline){handler.removeCallbacks(countdown);autoStatus=null;autoButton=null;ScrollView scroll=new ScrollView(this);root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(20),dp(35),dp(20),dp(24));root.setBackgroundColor(Color.rgb(245,248,252));scroll.addView(root);setContentView(scroll);text("ODIDIALER   /   SIM CALLING",13,blue);text(headline,29,navy);notice=text("",14,navy);}
 TextView text(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setPadding(0,dp(5),0,dp(8));root.addView(t);return t;}
 Button button(String s,Runnable r){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setOnClickListener(v->r.run());root.addView(b);return b;}
 EditText input(String hint,int type){EditText t=new EditText(this);t.setHint(hint);t.setInputType(type);root.addView(t);return t;}
 void msg(String s){if(notice!=null)notice.setText(s);}
 boolean role(){return getSystemService(RoleManager.class).isRoleHeld(RoleManager.ROLE_DIALER);}
 void setup(){RoleManager rm=getSystemService(RoleManager.class);if(!rm.isRoleAvailable(RoleManager.ROLE_DIALER)){msg("Default phone app role is unavailable on this device.");return;}if(!role()){startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_DIALER),11);return;}if(checkSelfPermission(Manifest.permission.CALL_PHONE)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.CALL_PHONE},12);return;}if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},13);return;}if(Build.VERSION.SDK_INT>=34&&!getSystemService(NotificationManager.class).canUseFullScreenIntent()){startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,Uri.parse("package:"+getPackageName())));return;}msg("SIM calling is ready.");}
 boolean ready(){if (!getPackageManager().hasSystemFeature(
        PackageManager.FEATURE_TELEPHONY)) {

    AutoSession.stop();

    msg("This device does not support SIM calling.");

    return false;
}if(!role()||checkSelfPermission(Manifest.permission.CALL_PHONE)!=PackageManager.PERMISSION_GRANTED||(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)||(Build.VERSION.SDK_INT>=34&&!getSystemService(NotificationManager.class).canUseFullScreenIntent())){msg("Complete phone setup first.");setup();return false;}return true;}
 void login(){base("Agent sign in");text("Access your assigned business contacts.",15,navy);EditText email=input("Work email",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS),password=input("Password",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);Button sign=button("Sign in",()->{if(busy)return;String e=email.getText().toString().trim(),p=password.getText().toString();if(e.isEmpty()||p.isEmpty()){msg("Enter email and password.");return;}busy=true;msg("Signing in…");Api.IO.execute(()->{try{Api.login(getApplicationContext(),e,p);runOnUiThread(()->{busy=false;password.setText("");if(dialNumber==null)load();});}catch(Exception ex){runOnUiThread(()->{busy=false;msg(ex.getMessage());});}});});sign.setEnabled(!busy);button("Open phone keypad",()->{dialNumber="";manual();});}
 void load(){if(busy||auxBusy||isFinishing()||!foreground)return;busy=true;if(autoStatus==null)base("Your calling queue");msg("Synchronizing…");Api.IO.execute(()->{JSONArray leads=new JSONArray(),stats=new JSONArray();JSONObject state=new JSONObject();String error="";try{Attempt.sync(getApplicationContext());leads=(JSONArray)Api.get(getApplicationContext(),"leads?select=id,business_name,phone&status=eq.pending&order=assigned_at.asc,id.asc&limit=100");stats=(JSONArray)Api.rpc(getApplicationContext(),"agent_stats",new JSONObject());if(stats.length()==0)throw new IllegalStateException("Agent account inactive or unavailable");state=(JSONObject)Api.rpc(getApplicationContext(),"get_dialer_state",new JSONObject());}catch(Exception e){error=e.getMessage();}final JSONArray l=leads,s=stats;final JSONObject ds=state;final String err=error;runOnUiThread(()->{busy=false;if(!isFinishing()&&foreground&&dialNumber==null){if(err.isEmpty()){applyState(ds);stateUnconfirmed=false;}else{stateUnconfirmed=true;AutoSession.stop();}queue(l,s,err);}});});}
 void applyState(JSONObject state){delaySeconds=Math.max(1,Math.min(300,state.optInt("delay_seconds",10)));auxReason=state.isNull("aux_reason")?"":state.optString("aux_reason","");auxBaseSeconds=state.optLong("aux_elapsed_seconds",0);auxClock=SystemClock.elapsedRealtime();if(!auxReason.isEmpty())AutoSession.stop();}
 String label(String reason){return reason.equals("bio_break")?"Bio break":reason.equals("lunch")?"Lunch":"Break";}
 String duration(long seconds){return String.format(java.util.Locale.ROOT,"%02d:%02d:%02d",seconds/3600,(seconds%3600)/60,seconds%60);}
 void auxMenu(){AutoSession.stop();handler.removeCallbacks(countdown);if(autoStatus!=null)autoStatus.setText("Auto dial paused");if(busy||auxBusy){msg("Dialing stopped. Wait for synchronization, then select AUX.");return;}new AlertDialog.Builder(this).setTitle("Select AUX reason").setItems(new String[]{"Break","Lunch","Bio break"},(d,w)->setAux(new String[]{"break","lunch","bio_break"}[w])).setNegativeButton("Cancel",(d,w)->tick()).setOnCancelListener(d->tick()).show();}
 void setAux(String reason){if(auxBusy||busy)return;AutoSession.stop();handler.removeCallbacks(countdown);auxBusy=true;msg("Saving AUX status…");Api.IO.execute(()->{try{JSONObject state=(JSONObject)Api.rpc(getApplicationContext(),"set_agent_aux",Api.obj("p_reason",reason==null?JSONObject.NULL:reason));runOnUiThread(()->{auxBusy=false;applyState(state);if(reason==null&&foreground)AutoSession.resumeAfterDelay();if(foreground)load();});}catch(Exception e){runOnUiThread(()->{auxBusy=false;AutoSession.stop();stateUnconfirmed=true;msg("AUX update not confirmed. Refresh before dialing: "+e.getMessage());nextLead=null;tick();});}});}
 void tick(){handler.removeCallbacks(countdown);if(!foreground||autoStatus==null||dialNumber!=null)return;long now=SystemClock.elapsedRealtime();if(!auxReason.isEmpty()){autoStatus.setText("AUX · "+label(auxReason)+" · "+duration(auxBaseSeconds+Math.max(0,now-auxClock)/1000));handler.postDelayed(countdown,1000);return;}if(autoButton!=null)autoButton.setText(AutoSession.armed?"Stop auto dial":"Start auto dial");if(!AutoSession.armed){autoStatus.setText("Auto dial stopped · delay "+delaySeconds+"s");return;}JSONObject pending=Attempt.read(this);if(!busy&&!auxBusy&&DialService.current()==null&&pending.has("event")&&!pending.optString("phase").equals("finished")&&System.currentTimeMillis()-pending.optLong("started")>120000){AutoSession.stop();load();return;}if(busy||auxBusy||DialService.current()!=null||pending.has("event")){autoStatus.setText("Waiting for call / synchronization");handler.postDelayed(countdown,500);return;}if(needsReload){load();return;}if(nextLead==null){AutoSession.stop();if(autoButton!=null){autoButton.setText("Start auto dial");autoButton.setEnabled(false);}autoStatus.setText("Queue finished · Auto dial stopped");return;}long left=AutoSession.remaining(now,delaySeconds);autoStatus.setText("Next call in "+((left+999)/1000)+"s · "+nextLead.optString("business_name"));if(left<=0&&hasWindowFocus()&&!getSystemService(KeyguardManager.class).isKeyguardLocked()){if(now-snapshot>30000){load();return;}JSONObject lead=nextLead;nextLead=null;needsReload=true;autoStatus.setText("Placing next SIM call…");place(lead.optString("phone"),lead.optString("id"));if(!Attempt.read(this).has("event")){AutoSession.stop();load();}else if(foreground)handler.postDelayed(countdown,500);return;}handler.postDelayed(countdown,Math.max(100,Math.min(500,left)));}
 void queue(JSONArray leads,JSONArray stats,String error){base("Your calling queue");snapshot=SystemClock.elapsedRealtime();nextLead=error.isEmpty()?leads.optJSONObject(0):null;if(!error.isEmpty())msg(error);else msg("Synced · showing up to 100 pending contacts");JSONObject a=Attempt.read(this);boolean locked=a.has("event");needsReload=locked;if(locked){text("Previous attempt: "+a.optString("phase"),16,navy);if(a.optString("phase").equals("finished")){text("Saved locally. Refresh to upload the call before continuing.",14,navy);}else if(DialService.current()==null&&System.currentTimeMillis()-a.optLong("started")>120000){button("Resolve unconfirmed attempt",()->new AlertDialog.Builder(this).setTitle("Keep lead pending?").setMessage("Only continue if there is no active call. The result was not confirmed by Android, so no statistics will be recorded and the lead remains pending.").setNegativeButton("Cancel",null).setPositiveButton("Keep pending",(d,w)->{AutoSession.stop();Attempt.clear(this);load();}).show());}else text("Wait for the call to end. If Android does not report it, recovery appears after two minutes.",14,navy);}
 if(stats.length()>0){JSONObject s=stats.optJSONObject(0);text("Pending  "+s.optInt("pending")+"   •   Today  "+s.optInt("today_attempted"),21,blue);text("Attempted: "+s.optInt("attempted")+"   Connected: "+s.optInt("connected")+"   Talk time: "+s.optLong("talk_seconds")/60+" min",14,navy);}
 autoStatus=text("",19,blue);Button auto=button(AutoSession.armed?"Stop auto dial":"Start auto dial",()->{if(AutoSession.armed){AutoSession.stop();load();return;}if(busy||auxBusy||stateUnconfirmed||!auxReason.isEmpty()||nextLead==null||!ready())return;new AlertDialog.Builder(this).setTitle("Start automatic SIM dialing?").setMessage("Only call authorized contacts. Next calls follow the admin delay. Keep this workspace open; stop or select AUX any time between calls.").setNegativeButton("Cancel",null).setPositiveButton("Start",(d,w)->{AutoSession.start();load();}).show();});autoButton=auto;auto.setEnabled(error.isEmpty()&&auxReason.isEmpty()&&(AutoSession.armed||(!locked&&nextLead!=null)));Button aux=button(auxReason.isEmpty()?"Pause / AUX":"Change AUX reason",this::auxMenu);aux.setEnabled(!locked&&error.isEmpty());if(!auxReason.isEmpty())button("End AUX & resume dialing",()->{if(ready())setAux(null);});handler.post(countdown);
 button("Phone setup / permissions",this::setup);button("Refresh & synchronize",this::load);button("Phone keypad (not tracked)",()->{AutoSession.stop();dialNumber="";manual();});Button out=button("Sign out",()->{if(busy||auxBusy||stateUnconfirmed)return;AutoSession.stop();Api.logout(this);login();});out.setEnabled(!locked&&auxReason.isEmpty());if(!error.isEmpty())return;
 for(int i=0;i<leads.length();i++){JSONObject l=leads.optJSONObject(i);if(l==null||l.optString("id").equals(a.optString("lead")))continue;View line=new View(this);line.setBackgroundColor(Color.LTGRAY);root.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));text(l.optString("business_name"),19,navy);text(l.optString("phone"),15,navy);Button call=button("Call using SIM",()->{AutoSession.stop();place(l.optString("phone"),l.optString("id"));});call.setEnabled(!locked&&auxReason.isEmpty()&&!AutoSession.armed);}
 if(leads.length()==0)text("No assigned contacts. Ask your admin to allocate leads.",15,navy);}
 void manual(){base("Phone keypad");EditText n=input("Phone number",InputType.TYPE_CLASS_PHONE);n.setText(dialNumber==null?"":dialNumber);button("Call",()->place(n.getText().toString().trim(),null));button("Phone setup",this::setup);button("Back to agent workspace",()->{dialNumber=null;setIntent(new Intent(this,MainActivity.class));if(Api.prefs(this).getString("uid","").isEmpty())login();else load();});}
 void place(String phone, String lead) {
    if (lead != null && (busy || auxBusy || stateUnconfirmed)) {
        msg("Wait for synchronization before dialing.");
        return;
    }
    if (!ready()) return;
    if (lead != null && !auxReason.isEmpty()) {
        msg("End AUX before calling.");
        return;
    }
    if (!phone.matches("[+0-9*#]{2,16}")) {
        msg("Enter a valid phone number.");
        return;
    }
    if (DialService.current() != null) {
        msg("Another call is active.");
        return;
    }
    if (Attempt.read(this).has("event")) {
        msg("Resolve previous tracked call before dialing.");
        return;
    }
    String event = null;
    try {
        Bundle extras = new Bundle();
        if (checkSelfPermission(Manifest.permission.CALL_PHONE)
                != PackageManager.PERMISSION_GRANTED) {
            AutoSession.stop();
            msg("Phone permission is required.");
            setup();
            return;
        }
        if (lead != null) {
            event = Attempt.start(this, lead, phone);
            Bundle marker = new Bundle();
            marker.putString("com.odilia.dialer.EVENT", event);
            extras.putBundle(TelecomManager.EXTRA_OUTGOING_CALL_EXTRAS, marker);
        }
        // Check again at the protected API call, not only in ready().
        if (checkSelfPermission(Manifest.permission.CALL_PHONE)
                != PackageManager.PERMISSION_GRANTED) {
            throw new SecurityException("Phone permission was revoked.");
        }
        TelecomManager telecom = getSystemService(TelecomManager.class);
        if (telecom == null) {
            throw new IllegalStateException("Telecom service is unavailable.");
        }
        telecom.placeCall(Uri.fromParts("tel", phone, null), extras);
        msg("Call requested. Use system SIM selection if shown.");
    } catch (SecurityException e) {
        if (event != null && Attempt.read(this).optString("phase").equals("launching")) {
            Attempt.clear(this);
        }
        AutoSession.stop();
        msg("Calling permission denied. Open Phone setup / permissions to continue.");
    } catch (Exception e) {
        if (event != null && Attempt.read(this).optString("phase").equals("launching")) {
            Attempt.clear(this);
        }
        AutoSession.stop();
        msg(e.getMessage());
    }
 }
}
