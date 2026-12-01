package xyz.dlz10.herstore;
import android.content.Context;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.UUID;
import org.json.JSONObject;
final class ApkDownloads {
 interface Progress {void update(String text);}
 static File fetch(Context context,JSONObject app,Progress progress) throws Exception {
  String expected=app.optString("sha256");if(!expected.matches("[a-fA-F0-9]{64}"))throw new Exception("Издатель не опубликовал SHA-256. Проверенная установка недоступна.");
  File root=new File(context.getFilesDir(),"verified");if(!root.isDirectory()&&!root.mkdirs())throw new Exception("Не удалось создать папку загрузки");
  String id=app.optString("id");if(!id.matches("[a-z0-9_]+"))throw new Exception("Некорректное приложение");
  File file=new File(root,id+"-"+UUID.randomUUID()+".apk"),partial=new File(root,file.getName()+".part");HttpURLConnection connection=null;boolean complete=false;
  try {
   URL url=new URL(app.getString("apkUrl"));
   for(int hop=0;hop<7;hop++){
    if(!url.getProtocol().equals("https"))throw new Exception("Небезопасная ссылка");String host=url.getHost();
    if(!(host.equals("github.com")||host.equals("release-assets.githubusercontent.com")||host.equals("objects.githubusercontent.com")||host.equals("hermax-app.web.app")||host.equals("hermax-dihz.vercel.app")))throw new Exception("Источник загрузки не разрешён");
    connection=(HttpURLConnection)url.openConnection();connection.setConnectTimeout(15000);connection.setReadTimeout(30000);connection.setInstanceFollowRedirects(false);
    int status=connection.getResponseCode();if(status>=300&&status<400){String location=connection.getHeaderField("Location");connection.disconnect();url=new URL(url,location);continue;}
    if(status!=200)throw new Exception("Сервер загрузки: "+status);break;
   }
   if(connection==null||connection.getResponseCode()!=200)throw new Exception("Слишком много перенаправлений");
   long total=connection.getContentLengthLong(),received=0,last=0;MessageDigest digest=MessageDigest.getInstance("SHA-256");
   try(InputStream input=connection.getInputStream();OutputStream out=new FileOutputStream(partial)){
    byte[] bytes=new byte[65536];int n;while((n=input.read(bytes))!=-1){received+=n;if(received>800L*1024*1024)throw new Exception("Превышен размер загрузки");digest.update(bytes,0,n);out.write(bytes,0,n);
     if(System.currentTimeMillis()-last>500){last=System.currentTimeMillis();progress.update("Загружено "+received/1048576+" МБ"+(total>0?" из "+total/1048576:""));}
    }
   }
   StringBuilder actual=new StringBuilder();for(byte b:digest.digest())actual.append(String.format("%02x",b));
   if(!actual.toString().equalsIgnoreCase(expected))throw new Exception("SHA-256 не совпал. Установка отменена.");
   if(!partial.renameTo(file))throw new Exception("Не удалось сохранить APK");complete=true;return file;
  }finally{if(connection!=null)connection.disconnect();if(!complete&&partial.getParentFile().equals(root))partial.delete();}
 }
}
