package xyz.dlz10.herstore;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.job.JobService;
import android.app.job.JobParameters;
import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
/** Best-effort periodic checks, explicitly not instant push. */
public class UpdateJob extends JobService {
 private volatile boolean stopped;
 public boolean onStartJob(JobParameters p){stopped=false;new Thread(()->{try{JSONArray apps=new ApiClient(this).call("/api/store?catalog=1",null,false).getJSONArray("apps");if(!stopped)record(this,apps,true);}catch(Exception ignored){}finally{jobFinished(p,false);}},"herstore-updates").start();return true;}
 public boolean onStopJob(JobParameters p){stopped=true;return true;}
 static void record(Context context,JSONArray apps,boolean notify){try{SharedPreferences prefs=context.getSharedPreferences("updates",0);JSONArray ids=new JSONArray(prefs.getString("subscriptions","[]"));for(int i=0;i<apps.length();i++){JSONObject app=apps.getJSONObject(i);boolean follows=false;for(int j=0;j<ids.length();j++)if(ids.optString(j).equals(app.optString("id")))follows=true;if(!follows)continue;String key="version_"+app.getString("id"),version=app.getString("version"),old=prefs.getString(key,"");if(!old.isEmpty()&&!old.equals(version)&&notify){NotificationManager manager=(NotificationManager)context.getSystemService(NOTIFICATION_SERVICE);if(manager!=null){if(android.os.Build.VERSION.SDK_INT>=26)manager.createNotificationChannel(new NotificationChannel("updates","Обновления приложений",3));Notification.Builder b=android.os.Build.VERSION.SDK_INT>=26?new Notification.Builder(context,"updates"):new Notification.Builder(context);android.app.PendingIntent open=android.app.PendingIntent.getActivity(context,0,new android.content.Intent(context,MainActivity.class),android.app.PendingIntent.FLAG_IMMUTABLE|android.app.PendingIntent.FLAG_UPDATE_CURRENT);manager.notify(app.getString("id").hashCode(),b.setSmallIcon(android.R.drawable.stat_sys_download_done).setContentTitle(app.getString("name")+" "+version).setContentText("Новая версия в HerStore").setContentIntent(open).setAutoCancel(true).build());}}prefs.edit().putString(key,version).apply();}}catch(Exception ignored){}}
}
