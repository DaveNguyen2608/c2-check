package local.ts8.check;
import android.app.Activity;
import android.os.*;
import android.widget.*;
import android.content.Intent;
import android.provider.Settings;
import java.io.*;
import java.net.*;
import java.util.*;
public class Check extends Activity {
 TextView out;
 String prop(String k){
  try(BufferedReader r=new BufferedReader(new InputStreamReader(new ProcessBuilder("/system/bin/getprop",k).start().getInputStream()))){
   String v=r.readLine(); if(v!=null && !v.isEmpty())return v;
  }catch(Exception ignored){} return "?";
 }
 public void onCreate(Bundle b){
  super.onCreate(b);
  LinearLayout box=new LinearLayout(this); box.setOrientation(1); box.setPadding(24,12,24,16); box.setBackgroundColor(0xff102233);
  LinearLayout row=new LinearLayout(this);box.addView(row);
  String[] names={"Đọc lại","Tùy chọn nhà phát triển","Wi-Fi","Thông tin máy"};
  String[] actions={"",Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS,Settings.ACTION_WIFI_SETTINGS,Settings.ACTION_DEVICE_INFO_SETTINGS};
  for(int i=0;i<names.length;i++){
   Button btn=new Button(this);btn.setText(names[i]);btn.setAllCaps(false);
   final String action=actions[i];
   btn.setOnClickListener(v->{if(action.isEmpty()){read();return;}try{startActivity(new Intent(action));}catch(Exception e){Toast.makeText(this,"Firmware không mở được mục này",Toast.LENGTH_LONG).show();}});
   row.addView(btn,new LinearLayout.LayoutParams(0,-2,i==1?2:1));
  }
  ScrollView sc=new ScrollView(this);out=new TextView(this);out.setTextSize(19);out.setTextColor(0xffdcfff4);out.setLineSpacing(5,1);sc.addView(out);box.addView(sc);setContentView(box);
 }
 protected void onResume(){super.onResume();read();}
 void read(){
  out.setText("Đang đọc thông tin C2…");
  new Thread(()->{
   StringBuilder s=new StringBuilder("IPv4 trên máy\n");
   try{for(NetworkInterface n: Collections.list(NetworkInterface.getNetworkInterfaces()))
    for(InetAddress a: Collections.list(n.getInetAddresses()))if(a instanceof Inet4Address && !a.isLoopbackAddress())s.append(n.getName()+"    "+a.getHostAddress()+"\n");
   }catch(Exception e){s.append("Không đọc được IP\n");}
   try{int d=Settings.Global.getInt(getContentResolver(),Settings.Global.ADB_ENABLED,-1);
    s.append("USB debugging    "+(d==1?"Bật":d==0?"Tắt":"?")+"\n");}catch(Exception ignored){}
   s.append("Cổng ADB (service / persist)    "+prop("service.adb.tcp.port")+" / "+prop("persist.adb.tcp.port")+"\n");
   try(Socket socket=new Socket()){socket.connect(new InetSocketAddress("127.0.0.1",5555),700);s.append("TCP 5555 nội bộ mở, cần xác nhận ADB từ laptop\n");}
   catch(Exception e){s.append("Không kết nối được 127.0.0.1:5555\n");}
   s.append("\nAndroid "+Build.VERSION.RELEASE+"   •   API "+Build.VERSION.SDK_INT+"   •   "+Build.MODEL+"\n"+Build.HARDWARE+" / "+Build.BOARD+" / "+Arrays.toString(Build.SUPPORTED_ABIS)+"\nBuild    "+Build.DISPLAY+"\nTopway    "+prop("ro.tw.version")+"\n"+Build.FINGERPRINT+"\n? = trống hoặc không đọc được");
   runOnUiThread(()->out.setText(s.toString()));
  }).start();
 }
}
