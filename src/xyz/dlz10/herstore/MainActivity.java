/* Copyright (c) 2026 @dlz10.xyz. Native HerStore: no WebView. */
package xyz.dlz10.herstore;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ClipData;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.util.UUID;
import java.util.HashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
 private ApiClient api;
 private final Handler main=new Handler(Looper.getMainLooper());
 private final ExecutorService worker=Executors.newFixedThreadPool(3);
 private final HashMap<String,String> drafts=new HashMap<>();
 private LinearLayout shell,content,nav,chatLog;
 private ScrollView scroll;
 private EditText composer;
 private TextView chatStatus,typingStatus,attachmentStatus;
 private JSONArray apps=new JSONArray();
 private JSONObject preferences=new JSONObject(),chat=new JSONObject(),imageDraft,selectedApp;
 private String page="catalog",peer="",replyTo="",draftId=UUID.randomUUID().toString(),query="";
 private int background,surface,ink,muted,accent,container,epoch;
 private long lastTyping;
 private boolean sending,visible,chatLoading;
 private interface Work{JSONObject run() throws Exception;}
 private interface Done{void accept(JSONObject result) throws Exception;}
 private final Runnable polling=new Runnable(){public void run(){if(visible&&api.loggedIn()&&page.equals("chat")&&!sending)loadChat(false);main.postDelayed(this,4000);}};
 private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
 @Override public void onCreate(Bundle state){super.onCreate(state);api=new ApiClient(this);palette();if(api.loggedIn())home();else welcome();receive(getIntent());}
 private void palette(){
  boolean dark=(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
  String mode=getPreferences(0).getString("theme","system");if(!mode.equals("system"))dark=mode.equals("dark");
  background=Color.parseColor(dark?"#131118":"#F8F5FC");surface=Color.parseColor(dark?"#211D29":"#FFFFFF");ink=Color.parseColor(dark?"#EBE4F2":"#211B2B");muted=Color.parseColor(dark?"#BDB4C8":"#71677D");accent=Color.parseColor(dark?"#D5BCFF":"#72539D");container=Color.parseColor(dark?"#403052":"#EBDDFA");
  getWindow().setStatusBarColor(background);getWindow().setNavigationBarColor(surface);getWindow().getDecorView().setSystemUiVisibility(dark?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
 }
 private GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
 private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);return l;}
 private TextView text(String value,int size,int color){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setPadding(0,dp(4),0,dp(4));return t;}
 private TextView title(String value){TextView t=text(value,26,ink);t.setTypeface(null,Typeface.BOLD);return t;}
 private Button button(String label,Runnable action){Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setTextSize(14);b.setTextColor(ink);b.setBackground(shape(container,18));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(50));p.setMargins(0,dp(8),0,dp(8));b.setLayoutParams(p);b.setOnClickListener(v->action.run());return b;}
 private LinearLayout card(){LinearLayout c=column();c.setPadding(dp(18),dp(16),dp(18),dp(16));c.setBackground(shape(surface,24));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(0,dp(10),0,dp(10));c.setLayoutParams(p);return c;}
 private EditText input(String hint){EditText e=new EditText(this);e.setTextColor(ink);e.setHintTextColor(muted);e.setTextSize(16);e.setHint(hint);e.setPadding(dp(14),dp(12),dp(14),dp(12));e.setBackground(shape(surface,16));return e;}
 private void frame(String heading,boolean tabs){
  epoch++;chatLoading=false;composer=null;chatStatus=null;attachmentStatus=null;
  shell=column();shell.setBackgroundColor(background);setContentView(shell);
  shell.setOnApplyWindowInsetsListener((view,insets)->{
   if(Build.VERSION.SDK_INT>=30){android.graphics.Insets bars=insets.getInsets(android.view.WindowInsets.Type.systemBars()),keyboard=insets.getInsets(android.view.WindowInsets.Type.ime());view.setPadding(bars.left,bars.top,bars.right,Math.max(bars.bottom,keyboard.bottom));}
   else view.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
   return insets;
  });shell.requestApplyInsets();
  LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);top.setPadding(dp(22),dp(16),dp(22),dp(16));top.addView(new Glyph(this,"store",accent),new LinearLayout.LayoutParams(dp(29),dp(29)));TextView name=title(heading);name.setPadding(dp(12),0,0,0);top.addView(name);shell.addView(top);
  scroll=new ScrollView(this);scroll.setFillViewport(true);content=column();content.setPadding(dp(20),0,dp(20),dp(16));scroll.addView(content);shell.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
  if(tabs){nav=new LinearLayout(this);nav.setBackground(shape(surface,24));nav.setPadding(dp(8),dp(8),dp(8),dp(8));tab("store","Каталог",()->{page="catalog";catalog();});tab("chat","Сообщения",this::inbox);tab("person","Аккаунт",this::account);shell.addView(nav);}
 }
 private void tab(String icon,String label,Runnable action){LinearLayout item=column();item.setGravity(Gravity.CENTER);item.addView(new Glyph(this,icon,accent),new LinearLayout.LayoutParams(dp(23),dp(23)));item.addView(text(label,11,ink));item.setContentDescription(label);item.setOnClickListener(v->action.run());nav.addView(item,new LinearLayout.LayoutParams(0,dp(58),1));}
 private void task(Work work,Done done){final int version=epoch;worker.execute(()->{try{JSONObject result=work.run();main.post(()->{if(isFinishing()||epoch!=version)return;try{done.accept(result);}catch(Exception ignored){notice("Не удалось отобразить ответ");}});}catch(Exception error){main.post(()->{if(isFinishing()||epoch!=version)return;chatLoading=false;if(error instanceof ApiClient.ApiException&&((ApiClient.ApiException)error).status==401){api.clear();welcome();}notice(error.getMessage()==null?"Нет связи с сервером":error.getMessage());});}});}
 private void notice(String message){Toast.makeText(this,message,Toast.LENGTH_LONG).show();}
 private void external(String url){try{Uri u=Uri.parse(url);if("https".equals(u.getScheme()))startActivity(new Intent(Intent.ACTION_VIEW,u));}catch(Exception ignored){notice("Не удалось открыть браузер");}}
 private void welcome(){page="welcome";frame("HerStore",false);LinearLayout c=card();c.addView(title("Твои приложения.\nОдин профиль."));c.addView(text("Каталог, обновления и личные сообщения. Войдите через системный браузер: существующий профиль на сайте будет доступен и здесь.",16,muted));c.addView(button("Войти через браузер",this::beginLogin));c.addView(button("Конфиденциальность",()->external(ApiClient.HOME+"/#privacy")));content.addView(c);}
 private void beginLogin(){task(()->{String verifier=ApiClient.random(),state=ApiClient.random();JSONObject result=api.call("/api/app-auth",new JSONObject().put("action","begin").put("challenge",ApiClient.challenge(verifier)).put("state",state).put("device","Android · "+Build.MANUFACTURER+" "+Build.MODEL),false);api.saveFlow(new JSONObject().put("id",result.getString("id")).put("verifier",verifier).put("state",state).put("createdAt",System.currentTimeMillis()));return result;},result->external(result.getString("url")));}
 @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);receive(i);}
 private void receive(Intent intent){
  Uri u=intent==null?null:intent.getData();if(u==null||!"herstore".equals(u.getScheme())||!"auth".equals(u.getHost()))return;intent.setData(null);JSONObject flow=api.flow();String id=u.getQueryParameter("id"),code=u.getQueryParameter("code"),state=u.getQueryParameter("state");
  if(id==null||code==null||state==null||!id.equals(flow.optString("id"))||!state.equals(flow.optString("state"))||System.currentTimeMillis()-flow.optLong("createdAt")>360000){notice("Запрос входа не совпал. Начните вход заново.");return;}
  task(()->{JSONObject result=api.call("/api/app-auth",new JSONObject().put("action","exchange").put("id",id).put("code",code).put("verifier",flow.getString("verifier")),false);api.save(result);api.clearFlow();return result;},result->home());
 }
 private void home(){page="catalog";catalog();task(()->api.call("/api/store",null,true),result->{preferences=result.getJSONObject("preferences");persistSubscriptions();});}
 private void catalog(){
  page="catalog";frame("HerStore",true);content.addView(text("Твои приложения, без лишнего",15,muted));EditText search=input("Поиск в каталоге");search.setSingleLine(true);search.setText(query);content.addView(search);LinearLayout list=column();content.addView(list);
  if(apps.length()==0)try{apps=new JSONArray(getPreferences(0).getString("catalog","[]"));}catch(Exception ignored){}renderApps(list,query);
  search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int b,int c){}public void afterTextChanged(android.text.Editable s){}public void onTextChanged(CharSequence s,int a,int b,int c){query=s.toString();renderApps(list,query);}});
  task(()->api.call("/api/store?catalog=1",null,false),result->{apps=result.getJSONArray("apps");getPreferences(0).edit().putString("catalog",apps.toString()).apply();renderApps(list,query);UpdateJob.record(this,apps,false);});
 }
 private void renderApps(LinearLayout list,String q){list.removeAllViews();for(int i=0;i<apps.length();i++){JSONObject app=apps.optJSONObject(i);if(app==null||!(app.optString("name")+app.optString("shortDesc")).toLowerCase().contains(q.toLowerCase()))continue;LinearLayout c=card();LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.addView(new Glyph(this,app.optString("id"),accent),new LinearLayout.LayoutParams(dp(45),dp(45)));LinearLayout info=column();info.setPadding(dp(14),0,0,0);info.addView(title(app.optString("name")));info.addView(text("v"+app.optString("version")+" · "+app.optString("sizeMb"),13,muted));row.addView(info);c.addView(row);c.addView(text(app.optString("shortDesc"),14,muted));c.addView(button("Подробнее",()->detail(app)));list.addView(c);}if(list.getChildCount()==0)list.addView(text("Ничего не найдено",16,muted));}
 private void detail(JSONObject app){
  selectedApp=app;page="detail";frame(app.optString("name"),true);content.addView(button("Назад в каталог",this::catalog));LinearLayout c=card();c.addView(title(app.optString("name")));c.addView(text("v"+app.optString("version")+" · "+app.optString("minAndroid"),14,muted));c.addView(text(app.optString("shortDesc"),16,ink));c.addView(button("Скачать и проверить APK",()->download(app)));c.addView(button(hasSubscription(app.optString("id"))?"Не следить за обновлениями":"Следить за обновлениями",()->toggleSubscription(app.optString("id"))));content.addView(c);
  JSONArray changes=app.optJSONArray("changelog");if(changes!=null)for(int i=0;i<changes.length();i++){JSONObject release=changes.optJSONObject(i);if(release==null)continue;LinearLayout releaseCard=card();releaseCard.addView(text(release.optString("tag")+" · "+release.optString("date"),18,ink));JSONArray items=release.optJSONArray("items");if(items!=null)for(int j=0;j<items.length();j++)releaseCard.addView(text(items.optString(j),14,muted));content.addView(releaseCard);}
  LinearLayout checksum=card();checksum.addView(text("SHA-256 издателя",15,ink));checksum.addView(text(app.optString("sha256").isEmpty()?"Не опубликована. Проверенная установка недоступна.":app.optString("sha256"),12,muted));content.addView(checksum);
 }
 private boolean hasSubscription(String id){JSONArray ids=preferences.optJSONArray("subscriptions");if(ids!=null)for(int i=0;i<ids.length();i++)if(id.equals(ids.optString(i)))return true;return false;}
 private static JSONObject object(String key,Object value){JSONObject result=new JSONObject();try{result.put(key,value);}catch(Exception ignored){}return result;}
 private void savePreferences(JSONObject update,Runnable next){task(()->api.call("/api/store",update,true),result->{preferences=result.getJSONObject("preferences");next.run();});}
 private void toggleSubscription(String id){JSONArray next=new JSONArray(),old=preferences.optJSONArray("subscriptions");if(old!=null)for(int i=0;i<old.length();i++)if(!id.equals(old.optString(i)))next.put(old.optString(i));if(!hasSubscription(id))next.put(id);savePreferences(object("subscriptions",next),()->{persistSubscriptions();detail(selectedApp);});}
 private void persistSubscriptions(){JSONArray ids=preferences.optJSONArray("subscriptions");getSharedPreferences("updates",0).edit().putString("subscriptions",ids==null?"[]":ids.toString()).apply();JobScheduler scheduler=(JobScheduler)getSystemService(JOB_SCHEDULER_SERVICE);if(scheduler!=null)scheduler.schedule(new JobInfo.Builder(2202,new ComponentName(this,UpdateJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(6*60*60*1000L).build());}
 private void account(){
  page="account";frame("Аккаунт",true);JSONObject user=api.user();LinearLayout c=card();c.addView(title(user.optString("name",user.optString("handle"))));c.addView(text("@"+user.optString("handle"),16,muted));c.addView(text("HerStore 2.0.1 · Нативное приложение",13,muted));
  c.addView(button("Кто может писать мне",()->new AlertDialog.Builder(this).setTitle("Входящие сообщения").setItems(new String[]{"Все с профилем","После моего первого сообщения","Никто"},(d,which)->savePreferences(object("messagePolicy",new String[]{"everyone","initiated","none"}[which]),()->notice("Настройка сохранена"))).show()));
  c.addView(button("Тема приложения",()->new AlertDialog.Builder(this).setTitle("Оформление").setItems(new String[]{"Как в системе","Светлая","Тёмная"},(d,which)->{getPreferences(0).edit().putString("theme",new String[]{"system","light","dark"}[which]).apply();palette();account();}).show()));
  c.addView(button("Уведомления об обновлениях",()->{if(Build.VERSION.SDK_INT>=33)requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},22);else notice("Проверка обновлений выполняется периодически в фоне");persistSubscriptions();}));c.addView(button("Мой профиль на сайте",()->external(ApiClient.HOME+"/#u="+user.optString("handle"))));
  c.addView(button("Выйти",()->new AlertDialog.Builder(this).setMessage("Завершить этот сеанс?").setPositiveButton("Выйти",(d,w)->task(()->api.call("/api/app-auth",new JSONObject().put("action","revoke").put("id",api.sessionId()),true),result->{api.clear();drafts.clear();getSharedPreferences("updates",0).edit().clear().apply();welcome();})).setNegativeButton("Отмена",null).show()));content.addView(c);
  LinearLayout devices=card();devices.addView(text("Подключённые приложения",18,ink));content.addView(devices);task(()->api.call("/api/app-auth",null,true),result->{JSONArray sessions=result.getJSONArray("sessions");for(int i=0;i<sessions.length();i++){JSONObject session=sessions.getJSONObject(i);devices.addView(text(session.optString("device")+(session.optBoolean("current")?" · Это устройство":""),14,muted));if(!session.optBoolean("current"))devices.addView(button("Отключить",()->task(()->api.call("/api/app-auth",new JSONObject().put("action","revoke").put("id",session.getString("id")),true),done->account())));}});
 }
 private void inbox(){
  page="inbox";frame("Сообщения",true);EditText handle=input("@юзернейм собеседника");handle.setSingleLine(true);content.addView(handle);content.addView(button("Написать",()->{String name=handle.getText().toString().replaceFirst("^@+","").trim().toLowerCase();if(!name.matches("[a-z0-9_]{3,64}")){notice("Укажите корректный юзернейм");return;}openChat(name);}));TextView loading=text("Загружаем диалоги…",15,muted);content.addView(loading);
  task(()->api.call("/api/messages",null,true),result->{content.removeView(loading);JSONArray list=result.getJSONArray("conversations");if(list.length()==0)content.addView(text("Пока нет диалогов. До первого ответа можно отправить три сообщения.",15,muted));for(int i=0;i<list.length();i++){JSONObject item=list.getJSONObject(i),user=item.getJSONObject("peer"),last=item.optJSONObject("last");LinearLayout c=card();c.addView(text(user.optString("name")+(item.optBoolean("unread")?" · Новое":""),18,ink));c.addView(text("@"+user.optString("handle"),12,muted));c.addView(text(last==null?"Пока нет сообщений":last.optString("text"),14,muted));c.setOnClickListener(v->openChat(user.optString("handle")));content.addView(c);}});
 }
 private void openChat(String handle){if(!peer.equals(handle)){imageDraft=null;replyTo="";draftId=UUID.randomUUID().toString();}peer=handle;page="chat";frame("@"+peer,true);content.addView(button("Все диалоги",this::inbox));typingStatus=text("",12,accent);content.addView(typingStatus);chatLog=column();content.addView(chatLog);loadChat(true);}
 private void loadChat(boolean initial){if(chatLoading)return;chatLoading=true;final String target=peer;task(()->api.call("/api/messages?peer="+Uri.encode(target),null,true),result->{chatLoading=false;if(!page.equals("chat")||!peer.equals(target))return;boolean changed=initial||result.optInt("sequence")!=chat.optInt("sequence")||result.optInt("peerReadSequence")!=chat.optInt("peerReadSequence")||result.optBoolean("blockedByMe")!=chat.optBoolean("blockedByMe")||result.optBoolean("blockedByPeer")!=chat.optBoolean("blockedByPeer");chat=result;typingStatus.setText(result.optBoolean("typing")?"Печатает…":"");if(changed)paintChat();else updateStatus();});}
 private void paintChat() throws Exception {
  boolean atEnd=composer==null||scroll.getChildAt(0).getHeight()-scroll.getScrollY()-scroll.getHeight()<dp(100);
  chatLog.removeAllViews();JSONArray messages=chat.getJSONArray("messages");if(chat.optBoolean("hasOlder"))chatLog.addView(button("Загрузить предыдущие",()->older(messages.optJSONObject(0).optInt("sequence"))));for(int i=0;i<messages.length();i++)addMessage(messages.getJSONObject(i),chatLog);
  if(composer==null){
   LinearLayout form=column();form.setPadding(dp(18),dp(6),dp(18),dp(6));form.setBackgroundColor(surface);chatStatus=text("",12,muted);form.addView(chatStatus);attachmentStatus=text("",12,accent);form.addView(attachmentStatus);composer=input("Сообщение");composer.setMaxLines(3);composer.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(2000)});composer.setText(drafts.getOrDefault(peer,""));form.addView(composer);
   LinearLayout actions=new LinearLayout(this);actions.addView(button("Фото",()->{Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT);pick.setType("image/*");pick.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(pick,24);}),new LinearLayout.LayoutParams(0,dp(44),1));actions.addView(button("Отправить",this::send),new LinearLayout.LayoutParams(0,dp(44),2));form.addView(actions);
   TextView block=text("Блокировка / разблокировка",12,accent);block.setPadding(0,dp(8),0,dp(8));block.setOnClickListener(v->block());form.addView(block);shell.addView(form,shell.getChildCount()-1);
   composer.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int b,int c){}public void afterTextChanged(android.text.Editable s){}public void onTextChanged(CharSequence s,int a,int b,int c){drafts.put(peer,s.toString());if(!sending){draftId=UUID.randomUUID().toString();if(chat.optInt("sequence")>0&&System.currentTimeMillis()-lastTyping>3000){lastTyping=System.currentTimeMillis();final String target=peer;final boolean active=s.length()>0;worker.execute(()->{try{api.call("/api/messages",new JSONObject().put("action","typing").put("peer",target).put("active",active),true);}catch(Exception ignored){}});}}}});
  }
  updateStatus();if(chat.optInt("sequence")>0){final int sequence=chat.optInt("sequence");final String target=peer;worker.execute(()->{try{api.call("/api/messages",new JSONObject().put("action","read").put("peer",target).put("sequence",sequence),true);}catch(Exception ignored){}});}if(atEnd)scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));
 }
 private void updateStatus(){if(composer==null)return;boolean locked=chat.optBoolean("blockedByMe")||chat.optBoolean("blockedByPeer")||chat.optBoolean("privacyLocked")||(!chat.optBoolean("unlimited")&&!chat.isNull("remaining")&&chat.optInt("remaining")==0);composer.setEnabled(!locked&&!sending);chatStatus.setText(chat.optBoolean("blockedByMe")?"Пользователь заблокирован":chat.optBoolean("blockedByPeer")||chat.optBoolean("privacyLocked")?"Переписка ограничена":locked?"Три сообщения отправлены. Дождитесь ответа.":chat.optBoolean("unlimited")?"Общение без лимита":chat.isNull("remaining")?"Ответьте, чтобы начать общение без лимита":"До первого ответа осталось: "+chat.optInt("remaining"));attachmentStatus.setText((imageDraft!=null?"Фото прикреплено. ":"")+(replyTo.isEmpty()?"":"Ответ на сообщение. ")+((imageDraft!=null||!replyTo.isEmpty())?"Нажмите, чтобы убрать.":""));attachmentStatus.setOnClickListener(v->{imageDraft=null;replyTo="";draftId=UUID.randomUUID().toString();updateStatus();});}
 private void addMessage(JSONObject message,LinearLayout into){
  LinearLayout bubble=card();bubble.setBackground(shape(message.optBoolean("mine")?container:surface,20));JSONObject quote=message.optJSONObject("reply");if(quote!=null)bubble.addView(text("Ответ: "+quote.optString("text","Фотография"),12,accent));
  if(message.has("image")){ImageView image=new ImageView(this);image.setAdjustViewBounds(true);image.setContentDescription("Фотография из переписки");bubble.addView(image,new LinearLayout.LayoutParams(-1,dp(170)));final String target=peer;task(()->api.call("/api/messages?peer="+Uri.encode(target)+"&image="+Uri.encode(message.getString("id")),null,true),result->{if(!image.isAttachedToWindow())return;String data=result.getJSONObject("image").getString("data");byte[] bytes=Base64.decode(data.substring(data.indexOf(',')+1),Base64.DEFAULT);Bitmap bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.length);image.setImageBitmap(bitmap);image.setOnClickListener(v->{ImageView full=new ImageView(this);full.setAdjustViewBounds(true);full.setImageBitmap(bitmap);new AlertDialog.Builder(this).setView(full).setPositiveButton("Закрыть",null).show();});});}
  bubble.addView(text(message.optString("text"),15,ink));String time=android.text.format.DateFormat.format("HH:mm",message.optLong("ts")).toString();if(message.optBoolean("mine")&&message.optInt("sequence")<=chat.optInt("peerReadSequence"))time+=" · Прочитано";bubble.addView(text(time,10,muted));TextView reply=text("Ответить",12,accent);reply.setPadding(0,dp(10),0,dp(10));reply.setOnClickListener(v->{replyTo=message.optString("id");draftId=UUID.randomUUID().toString();updateStatus();if(composer!=null)composer.requestFocus();});bubble.addView(reply);into.addView(bubble);
 }
 private void older(int sequence){task(()->api.call("/api/messages?peer="+Uri.encode(peer)+"&before="+sequence,null,true),result->{JSONArray messages=result.getJSONArray("messages");LinearLayout previous=column();if(result.optBoolean("hasOlder"))previous.addView(button("Ещё предыдущие",()->older(messages.optJSONObject(0).optInt("sequence"))));for(int i=0;i<messages.length();i++)addMessage(messages.getJSONObject(i),previous);chatLog.addView(previous,0);});}
 private void send(){
  if(sending||composer==null||!composer.isEnabled())return;String bodyText=composer.getText().toString();if(bodyText.trim().isEmpty()&&imageDraft==null)return;sending=true;updateStatus();final JSONObject image=imageDraft;final String reply=replyTo,id=draftId,target=peer;final int version=epoch;
  worker.execute(()->{try{JSONObject body=new JSONObject().put("action","send").put("peer",target).put("id",id).put("text",bodyText);if(image!=null)body.put("image",image);if(!reply.isEmpty())body.put("replyTo",reply);JSONObject result=api.call("/api/messages",body,true);main.post(()->{sending=false;if(bodyText.equals(drafts.get(target)))drafts.remove(target);if(epoch!=version||!page.equals("chat"))return;chat=result;composer.setText("");imageDraft=null;replyTo="";draftId=UUID.randomUUID().toString();try{paintChat();}catch(Exception ignored){notice("Не удалось обновить переписку");}});}catch(Exception error){main.post(()->{sending=false;if(epoch==version){updateStatus();notice(error.getMessage());loadChat(false);}});}});
 }
 private void block(){boolean blocked=!chat.optBoolean("blockedByMe");new AlertDialog.Builder(this).setMessage(blocked?"Запретить новые сообщения в обе стороны?":"Разблокировать собеседника?").setPositiveButton(blocked?"Заблокировать":"Разблокировать",(d,w)->task(()->api.call("/api/messages",new JSONObject().put("action","block").put("peer",peer).put("blocked",blocked),true),result->openChat(peer))).setNegativeButton("Отмена",null).show();}
 @Override protected void onActivityResult(int request,int result,Intent data){
  super.onActivityResult(request,result,data);if(request!=24||result!=RESULT_OK||data==null||data.getData()==null)return;final Uri uri=data.getData();
  task(()->{BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;try(InputStream input=getContentResolver().openInputStream(uri)){BitmapFactory.decodeStream(input,null,bounds);}if(bounds.outWidth<1||bounds.outHeight<1||(long)bounds.outWidth*bounds.outHeight>50000000)throw new Exception("Слишком большое изображение");BitmapFactory.Options options=new BitmapFactory.Options();options.inSampleSize=1;while(Math.max(bounds.outWidth,bounds.outHeight)/options.inSampleSize>1920)options.inSampleSize*=2;Bitmap bitmap;try(InputStream input=getContentResolver().openInputStream(uri)){bitmap=BitmapFactory.decodeStream(input,null,options);}if(bitmap==null)throw new Exception("Фотография не открылась");float scale=Math.min(1f,1280f/Math.max(bitmap.getWidth(),bitmap.getHeight()));Bitmap scaled=Bitmap.createScaledBitmap(bitmap,Math.max(1,Math.round(bitmap.getWidth()*scale)),Math.max(1,Math.round(bitmap.getHeight()*scale)),true);ByteArrayOutputStream output=new ByteArrayOutputStream();for(int quality=82;quality>=22;quality-=12){output.reset();scaled.compress(Bitmap.CompressFormat.JPEG,quality,output);if(output.size()<134000)break;}if(output.size()>134000)throw new Exception("Не удалось сжать фотографию");JSONObject photo=new JSONObject().put("data","data:image/jpeg;base64,"+Base64.encodeToString(output.toByteArray(),Base64.NO_WRAP)).put("width",scaled.getWidth()).put("height",scaled.getHeight());if(scaled!=bitmap)scaled.recycle();bitmap.recycle();return photo;},photo->{imageDraft=photo;draftId=UUID.randomUUID().toString();updateStatus();});
 }
 private void download(JSONObject app){TextView progress=text("Подготовка загрузки…",14,accent);content.addView(progress);final int version=epoch;worker.execute(()->{try{File file=ApkDownloads.fetch(this,app,value->main.post(()->progress.setText(value)));main.post(()->{if(epoch!=version)return;progress.setText("SHA-256 совпал. Файл проверен.");content.addView(button("Установить "+app.optString("name"),()->install(file)));});}catch(Exception error){main.post(()->{if(epoch==version){progress.setText("Загрузка не завершена");notice(error.getMessage());}});}});}
 private void install(File file){if(Build.VERSION.SDK_INT>=26&&!getPackageManager().canRequestPackageInstalls()){new AlertDialog.Builder(this).setMessage("Разрешите установку из HerStore, затем снова нажмите «Установить».").setPositiveButton("Настройки",(d,w)->startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())))).setNegativeButton("Отмена",null).show();return;}Uri uri=Uri.parse("content://"+getPackageName()+".apk/"+file.getName());Intent intent=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);intent.setClipData(ClipData.newRawUri("APK",uri));try{startActivity(intent);}catch(Exception ignored){notice("Не найден установщик APK");}}
 @Override protected void onResume(){super.onResume();visible=true;main.removeCallbacks(polling);main.postDelayed(polling,4000);}
 @Override protected void onPause(){super.onPause();visible=false;main.removeCallbacks(polling);}
 @Override public void onBackPressed(){if(page.equals("chat"))inbox();else if(!page.equals("catalog")&&!page.equals("welcome"))catalog();else super.onBackPressed();}
 @Override protected void onDestroy(){main.removeCallbacksAndMessages(null);worker.shutdownNow();super.onDestroy();}
}
