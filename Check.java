package local.ts8.check;

import android.app.*;
import android.content.*;
import android.graphics.drawable.GradientDrawable;
import android.net.wifi.WifiManager;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

public class Check extends Activity {
    static final int INK=0xffeef6fc, MUTE=0xffb8cddd, MINT=0xff69ebc3, GOLD=0xffffcc70;
    final Handler timer=new Handler(Looper.getMainLooper());
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    TextView status, endpoint, hint, detail;
    boolean active, busy;
    String report="";
    int dp(int n){return Math.round(getResources().getDisplayMetrics().density*n);}
    LinearLayout box(LinearLayout parent,boolean horizontal){
        LinearLayout l=new LinearLayout(this);
        l.setOrientation(horizontal?0:1);
        if(parent!=null)parent.addView(l,-1,-2);
        return l;
    }
    TextView label(LinearLayout l,String s,int size,int color){
        TextView v=new TextView(this);
        v.setText(s); v.setTextSize(size); v.setTextColor(color);
        v.setPadding(0,dp(3),0,dp(3));l.addView(v,-1,-2);return v;
    }
    void paint(View v,int color){
        GradientDrawable g=new GradientDrawable();
        g.setCornerRadius(dp(12));g.setColor(color);v.setBackground(g);
    }
    void button(LinearLayout row,String title,Runnable action){
        Button v=new Button(this);v.setText(title);v.setAllCaps(false);v.setTextSize(16);
        v.setTextColor(INK);paint(v,0xff24425a);v.setPadding(dp(4),0,dp(4),0);
        v.setOnClickListener(w->action.run());
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(60),1);
        lp.setMargins(dp(3),dp(10),dp(3),dp(6));row.addView(v,lp);
    }
    void settings(String name){
        try{startActivity(new Intent(name));}
        catch(Exception e){
            try{startActivity(new Intent(Settings.ACTION_SETTINGS));}
            catch(Exception ignored){Toast.makeText(this,"Hãy mở Cài đặt trên C2",Toast.LENGTH_LONG).show();}
        }
    }
    public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        ScrollView scroll=new ScrollView(this);scroll.setBackgroundColor(0xff091624);
        LinearLayout root=box(null,false);scroll.addView(root);
        root.setPadding(dp(20),dp(10),dp(20),dp(18));setContentView(scroll);
        label(root,"C2 CHECK    /    1.1       •       Chỉ dùng khi xe đỗ, trên Wi-Fi riêng",16,MUTE);
        LinearLayout panel=box(root,false);paint(panel,0xff132c40);
        panel.setPadding(dp(18),dp(10),dp(18),dp(12));
        status=label(panel,"Đang kiểm tra…",19,MINT);
        endpoint=label(panel,"",32,INK);endpoint.setTextIsSelectable(true);
        hint=label(panel,"",18,INK);
        LinearLayout row=box(root,true);
        button(row,"Wi-Fi",()->settings(Settings.ACTION_WIFI_SETTINGS));
        button(row,"Nhà phát triển",()->settings(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
        button(row,"Thông tin máy",()->settings(Settings.ACTION_DEVICE_INFO_SETTINGS));
        button(row,"Sao chép",()->{
            if(report.isEmpty())return;
            ((ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("C2",report));
            Toast.makeText(this,"Đã chép thông tin vào C2",Toast.LENGTH_SHORT).show();
        });
        detail=label(root,"",16,MUTE);
        label(root,"Tự kiểm tra mỗi 5 giây khi mở ứng dụng. Chỉ chấp nhận yêu cầu gỡ lỗi từ laptop của bạn. Không cần root để dùng scrcpy.",15,MUTE);
    }
    protected void onResume(){super.onResume();active=true;refresh();}
    protected void onPause(){active=false;timer.removeCallbacks(tick);super.onPause();}
    protected void onDestroy(){worker.shutdownNow();super.onDestroy();}
    final Runnable tick=this::refresh;
    static int port(String s){
        try{int p=Integer.parseInt(s);if(p>0 && p<=65535)return p;}catch(Exception ignored){}
        return 0;
    }
    static Map<String,String> properties(){
        Map<String,String> values=new HashMap<>();
        try(BufferedReader r=new BufferedReader(new InputStreamReader(new ProcessBuilder("/system/bin/getprop").start().getInputStream()))){
            String line;
            while((line=r.readLine())!=null){
                int n=line.indexOf("]: [");
                if(n>1 && line.endsWith("]"))values.put(line.substring(1,n),line.substring(n+4,line.length()-1));
            }
        }catch(Exception ignored){}
        return values;
    }
    static String value(Map<String,String> m,String key){
        String v=m.get(key);return v==null || v.isEmpty()?"?":v;
    }
    @SuppressWarnings("deprecation")
    String wifi(){
        try{
            WifiManager wm=(WifiManager)getApplicationContext().getSystemService(WIFI_SERVICE);
            int i=wm.getConnectionInfo().getIpAddress();
            if(i!=0)return (i&255)+"."+((i>>>8)&255)+"."+((i>>>16)&255)+"."+(i>>>24);
        }catch(Exception ignored){}
        try{
            for(NetworkInterface n:Collections.list(NetworkInterface.getNetworkInterfaces()))
                if(n.getName().startsWith("wlan") || n.getName().startsWith("wifi"))
                    for(InetAddress a:Collections.list(n.getInetAddresses()))
                        if(a instanceof Inet4Address && a.isSiteLocalAddress())return a.getHostAddress();
        }catch(Exception ignored){}
        return "";
    }
    static boolean listening(int p){
        try(Socket socket=new Socket()){
            socket.connect(new InetSocketAddress("127.0.0.1",p),600);return true;
        }catch(Exception ignored){return false;}
    }
    void refresh(){
        if(busy || !active)return;
        busy=true;
        worker.execute(()->{
            Map<String,String> m=properties();
            String service=value(m,"service.adb.tcp.port"),persist=value(m,"persist.adb.tcp.port");
            String ip=wifi();
            int config=port(service.equals("?")?persist:service);
            int p=config==0?5555:config;
            boolean open=listening(p);
            if(!open && p!=5555 && listening(5555)){open=true;p=5555;}
            int usb=-1;
            try{usb=Settings.Global.getInt(getContentResolver(),Settings.Global.ADB_ENABLED,-1);}catch(Exception ignored){}
            String title,action;
            if(ip.isEmpty()){
                title="Chưa thấy IPv4 Wi-Fi";
                action="Bấm Wi-Fi và kết nối C2 với cùng mạng riêng như laptop. Nếu dùng điểm phát, kiểm tra mạng có cho hai máy liên lạc.";
            }else if(open){
                title="Cổng TCP nội bộ mở  •  Cần laptop xác nhận ADB";
                action="Mở C2.cmd trên laptop, nhập địa chỉ trên. Nếu C2 hỏi quyền gỡ lỗi, kiểm tra đúng laptop rồi chọn Cho phép.";
            }else if(usb==0){
                title="Gỡ lỗi USB đang tắt";
                action="Mở Nhà phát triển, bật Gỡ lỗi USB rồi quay lại. Android 6 có thể vẫn cần USB dữ liệu hoặc tùy chọn ADB qua mạng của hãng.";
            }else{
                title="Chưa kết nối được cổng nội bộ";
                action="Tìm ADB qua mạng trong Nhà phát triển. Nếu không có, cần cổng USB dữ liệu nhận laptop để dùng chế độ USB của C2.cmd. Gửi ảnh trang này nếu USB không nhận.";
            }
            String address=ip.isEmpty()?"Chờ Wi-Fi…":ip+":"+p;
            boolean su=false;
            try{su=new File("/system/xbin/su").exists()||new File("/system/bin/su").exists();}catch(Exception ignored){}
            String info="Gỡ lỗi USB  "+(usb==1?"Bật":usb==0?"Tắt":"?")+"     •     adbd  "+value(m,"init.svc.adbd")+"     •     TCP "+p+"  "+(open?"mở":"chưa xác nhận")+
                "\nCổng ADB tạm / cố định   "+service+" / "+persist+"     •     su  "+(su?"có tệp":"chưa thấy")+" (chưa thử quyền root)"+
                "\nAndroid "+Build.VERSION.RELEASE+"  /  API "+Build.VERSION.SDK_INT+"     •     "+Build.MODEL+"     •     "+Build.HARDWARE+" / "+Build.BOARD+"     •     "+Arrays.toString(Build.SUPPORTED_ABIS)+
                "\nBuild   "+Build.DISPLAY+"     •     Topway   "+value(m,"ro.tw.version")+"\n"+Build.FINGERPRINT+"\n? = không đọc được hoặc chưa đặt. 5555 là cổng thử mặc định.";
            int color=open&&!ip.isEmpty()?MINT:GOLD;
            timer.post(()->{
                busy=false;if(!active)return;
                status.setText(title);status.setTextColor(color);endpoint.setText(address);
                hint.setText(action);detail.setText(info);report=address+"\n"+title+"\n"+info;
                timer.postDelayed(tick,5000);
            });
        });
    }
}
