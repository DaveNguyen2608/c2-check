package local.ts8.check;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.*;
import android.provider.Settings;
import android.util.DisplayMetrics;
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
        label(root,"C2 CHECK    /    1.2       •       Chỉ dùng khi xe đỗ, trên Wi-Fi riêng",16,MUTE);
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
        LinearLayout tools=box(root,true);
        button(tools,"Mở menu kỹ thuật",this::openEngineer);
        button(tools,"Tìm menu ẩn",this::findMenus);
        button(tools,"Thử mở cổng ADB",this::askPort);
        button(tools,"Thông số máy",this::showSpecs);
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
            }else if(usb==1 && !value(m,"init.svc.adbd").equals("running")){
                title="Gỡ lỗi USB đã bật nhưng dịch vụ ADB không chạy";
                action="Bấm Mở menu kỹ thuật, vào DEBUG&LOG rồi ADB shell, dán lệnh đã chép sẵn và bấm Start. Sau đó tắt rồi bật lại Gỡ lỗi USB.";
            }else{
                title="Chưa kết nối được cổng nội bộ";
                action="Thử nút Mở menu kỹ thuật hoặc Thử mở cổng ADB. Nếu không được, cần cổng USB dữ liệu nhận laptop để dùng chế độ USB của C2.cmd. Gửi ảnh trang này nếu USB không nhận.";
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

    // ---- 1.2: menu kỹ thuật, dò menu ẩn, thử cổng ADB, thông số máy ----
    static final String COMMAND="setprop service.adb.tcp.port 5555";
    static final String[] WANTED={"engineer","engmode","factory","debuglog","adb","shell","terminal"};
    static final String[] RISKY={"reset","recovery","wipe","erase","clear","format","imei","calib","update","upgrade","flash","nvram"};

    void copy(String text){
        try{((ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("C2",text));}
        catch(Exception ignored){}
    }
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    void show(String title,String body){
        if(isFinishing())return;
        ScrollView sv=new ScrollView(this);
        TextView t=new TextView(this);
        t.setText(body);t.setTextSize(16);t.setTextColor(INK);t.setTextIsSelectable(true);
        t.setPadding(dp(22),dp(10),dp(22),dp(10));sv.addView(t);
        new AlertDialog.Builder(this).setTitle(title).setView(sv)
            .setPositiveButton("Đóng",null)
            .setNeutralButton("Sao chép",(d,w)->{copy(body);toast("Đã chép vào C2");}).show();
    }
    /** Chạy việc nặng ngoài luồng giao diện; chỉ hiện kết quả khi ứng dụng còn mở. */
    void later(String wait,Callable<Runnable> job){
        toast(wait);
        worker.execute(()->{
            Runnable done;
            try{done=job.call();}
            catch(Throwable e){String err=String.valueOf(e);done=()->show("Không thực hiện được",err);}
            Runnable r=done;
            timer.post(()->{if(active && r!=null)r.run();});
        });
    }

    void openEngineer(){
        copy(COMMAND);
        StringBuilder log=new StringBuilder();
        String pkg="com.sprd.engineermode";
        try{
            startActivity(new Intent().setClassName(pkg,pkg+".EngineerModeActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            toast("Vào DEBUG&LOG > ADB shell, dán lệnh rồi bấm Start. Không đổi mục khác.");return;
        }catch(ActivityNotFoundException e){log.append("• Mở thẳng: máy không có menu Spreadtrum tiêu chuẩn.\n");}
        catch(Exception e){log.append("• Mở thẳng: bị chặn (").append(e.getClass().getSimpleName()).append(").\n");}
        try{
            Intent i=getPackageManager().getLaunchIntentForPackage(pkg);
            if(i!=null){startActivity(i);toast("Vào DEBUG&LOG > ADB shell, dán lệnh rồi bấm Start.");return;}
            log.append("• Biểu tượng khởi chạy: không có.\n");
        }catch(Exception e){log.append("• Biểu tượng khởi chạy: bị chặn.\n");}
        try{
            Intent code=new Intent("android.provider.Telephony.SECRET_CODE",Uri.parse("android_secret_code://83781"));
            if(getPackageManager().queryBroadcastReceivers(code,0).isEmpty())log.append("• Mã *#*#83781#*#*: không ứng dụng nào nhận.\n");
            else{sendBroadcast(code);log.append("• Mã *#*#83781#*#*: đã gửi. Nếu menu không tự hiện, máy đang chặn.\n");}
        }catch(Exception e){log.append("• Mã *#*#83781#*#*: bị hệ thống chặn.\n");}
        // Nếu mã mở được menu thì ứng dụng này đã lùi về sau và hộp thoại không cần hiện.
        timer.postDelayed(()->{if(active)show("Chưa mở được menu kỹ thuật",log+"\nBấm Tìm menu ẩn để dò các menu khác có trên máy, rồi chụp gửi lại.");},1800);
    }

    static boolean has(String s,String[] words){for(String w:words)if(s.contains(w))return true;return false;}
    static boolean candidate(String pkg,String cls){
        String p=pkg.toLowerCase(Locale.ROOT),c=cls.toLowerCase(Locale.ROOT);
        if(p.equals("local.ts8.check") || has(c,RISKY))return false;
        return has(p,WANTED) || has(c,WANTED) || p.startsWith("com.tw.") && c.contains("setting");
    }
    void findMenus(){
        later("Đang dò, đợi vài giây…",()->{
            PackageManager pm=getPackageManager();
            List<ComponentName> found=new ArrayList<>();
            List<String> names=new ArrayList<>();
            StringBuilder locked=new StringBuilder();
            for(ApplicationInfo a:pm.getInstalledApplications(0)){
                if((a.flags&ApplicationInfo.FLAG_SYSTEM)==0)continue;
                PackageInfo info;
                try{info=pm.getPackageInfo(a.packageName,PackageManager.GET_ACTIVITIES);}catch(Exception e){continue;}
                if(info.activities==null)continue;
                for(ActivityInfo x:info.activities){
                    if(!candidate(a.packageName,x.name))continue;
                    String shortName=x.name.substring(x.name.lastIndexOf('.')+1);
                    if(!x.exported || !x.enabled || x.permission!=null){locked.append(a.packageName).append(" / ").append(shortName).append('\n');continue;}
                    found.add(new ComponentName(a.packageName,x.name));
                    names.add(shortName+"\n"+a.packageName);
                }
            }
            String hidden=locked.toString();
            return ()->{
                if(found.isEmpty()){show("Không có menu mở được",hidden.isEmpty()?"Máy không có menu kỹ thuật nào phù hợp.":"Có trên máy nhưng hệ thống khóa:\n\n"+hidden);return;}
                new AlertDialog.Builder(this).setTitle("Tìm thấy "+found.size()+" menu  •  Chỉ mở xem, không đổi cài đặt")
                    .setItems(names.toArray(new String[0]),(d,i)->{
                        copy(COMMAND);
                        try{startActivity(new Intent().setComponent(found.get(i)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}
                        catch(Exception e){show("Không mở được",names.get(i)+"\n\n"+e);}
                    })
                    .setNeutralButton("Menu bị khóa",(d,w)->show("Menu bị hệ thống khóa",hidden.isEmpty()?"Không có.":hidden))
                    .setNegativeButton("Đóng",null).show();
            };
        });
    }

    void askPort(){
        new AlertDialog.Builder(this).setTitle("Thử mở cổng ADB 5555")
            .setMessage("Chỉ làm trên Wi-Fi riêng, vì máy khác cùng mạng có thể gửi yêu cầu kết nối. Lệnh mất tác dụng khi khởi động lại C2.\n\nAndroid thường không cho ứng dụng đổi cổng này, nên có thể bị từ chối.")
            .setPositiveButton("Thử mở",(d,w)->setPort("5555"))
            .setNeutralButton("Đóng cổng",(d,w)->setPort("-1"))
            .setNegativeButton("Hủy",null).show();
    }
    void setPort(String port){
        later("Đang thử…",()->{
            java.lang.Process p=new ProcessBuilder("/system/bin/setprop","service.adb.tcp.port",port).redirectErrorStream(true).start();
            StringBuilder out=new StringBuilder();
            try(BufferedReader r=new BufferedReader(new InputStreamReader(p.getInputStream()))){
                String line;while((line=r.readLine())!=null)out.append(line).append('\n');
            }
            int exit=p.waitFor();
            Thread.sleep(300);
            String now=value(properties(),"service.adb.tcp.port");
            boolean ok=now.equals(port);
            return ()->{
                if(!ok){
                    copy(COMMAND);
                    show("Máy từ chối lệnh","Cổng hiện tại: "+now+"\nMã kết quả: "+exit+"\n"+out+"\nHãy dùng nút Mở menu kỹ thuật. Lệnh đã chép sẵn để dán:\n"+COMMAND);return;
                }
                new AlertDialog.Builder(this).setTitle("Máy đã nhận lệnh")
                    .setMessage("Còn một bước: vào Nhà phát triển, tắt Gỡ lỗi USB, đợi 5 giây rồi bật lại. Sau đó quay về đây xem trạng thái cổng.")
                    .setPositiveButton("Nhà phát triển",(d,w)->settings(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                    .setNegativeButton("Đóng",null).show();
            };
        });
    }

    static String read(String path){
        try(BufferedReader r=new BufferedReader(new FileReader(path))){String s=r.readLine();return s==null?"?":s.trim();}
        catch(Exception e){return "?";}
    }
    /** Dòng "Key:   123 kB" trong /proc/meminfo, đổi sang MB; -1 nếu không có. */
    static long memLine(String line,String key){
        if(!line.startsWith(key+":"))return -1;
        try{return Long.parseLong(line.replaceAll("[^0-9]",""))/1024;}catch(Exception e){return -1;}
    }
    /** Cảm biến có máy báo độ, có máy báo phần nghìn độ. */
    static String celsius(String raw){
        try{
            double v=Double.parseDouble(raw);
            if(Math.abs(v)>=1000)v/=1000;
            return v<=0||v>150?null:String.format(Locale.ROOT,"%.0f°C",v);
        }catch(Exception e){return null;}
    }
    static String mhz(String khz){try{return Long.parseLong(khz)/1000+" MHz";}catch(Exception e){return "?";}}
    String version(String pkg){
        try{PackageInfo p=getPackageManager().getPackageInfo(pkg,0);return p.versionName+(p.applicationInfo.enabled?"":" (đang tắt)");}
        catch(Exception e){return "chưa cài";}
    }
    @SuppressWarnings("deprecation")
    void showSpecs(){
        later("Đang đo, đợi khoảng 10 giây…",()->{
            StringBuilder s=new StringBuilder();
            ActivityManager am=(ActivityManager)getSystemService(ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi=new ActivityManager.MemoryInfo();am.getMemoryInfo(mi);
            s.append("RAM  còn ").append(mi.availMem>>20).append(" / ").append(mi.totalMem>>20).append(" MB")
             .append(mi.lowMemory?"  •  ĐANG THIẾU RAM":"").append("  •  ngưỡng thiếu ").append(mi.threshold>>20).append(" MB\n");
            long st=-1,sf=-1;
            try(BufferedReader r=new BufferedReader(new FileReader("/proc/meminfo"))){
                String line;while((line=r.readLine())!=null){st=Math.max(st,memLine(line,"SwapTotal"));sf=Math.max(sf,memLine(line,"SwapFree"));}
            }catch(Exception ignored){}
            s.append("Swap  ").append(st<0?"?":"còn "+sf+" / "+st+" MB").append('\n');
            StatFs fs=new StatFs(Environment.getDataDirectory().getPath());
            s.append("Bộ nhớ ứng dụng  còn ").append(fs.getAvailableBytes()>>20).append(" / ").append(fs.getTotalBytes()>>20).append(" MB\n");
            s.append("Tốc độ ghi  ").append(writeSpeed()).append('\n');
            String cpu="/sys/devices/system/cpu/";
            s.append("CPU  lõi bật ").append(read(cpu+"online")).append(" / ").append(read(cpu+"possible"))
             .append("  •  ").append(mhz(read(cpu+"cpu0/cpufreq/scaling_cur_freq"))).append(" / tối đa ").append(mhz(read(cpu+"cpu0/cpufreq/cpuinfo_max_freq")))
             .append("  •  ").append(read(cpu+"cpu0/cpufreq/scaling_governor")).append("\nTải  ").append(read("/proc/loadavg")).append('\n');
            StringBuilder heat=new StringBuilder();
            for(int i=0;i<12;i++){
                String t=celsius(read("/sys/class/thermal/thermal_zone"+i+"/temp"));
                if(t!=null)heat.append(read("/sys/class/thermal/thermal_zone"+i+"/type")).append(' ').append(t).append("   ");
            }
            s.append("Nhiệt độ  ").append(heat.length()==0?"không đọc được":heat).append('\n');
            long up=SystemClock.elapsedRealtime()/60000;
            s.append("Đã chạy  ").append(up/60).append(" giờ ").append(up%60).append(" phút  •  kernel ").append(System.getProperty("os.version")).append('\n');
            DisplayMetrics dm=new DisplayMetrics();getWindowManager().getDefaultDisplay().getRealMetrics(dm);
            s.append("Màn hình  ").append(dm.widthPixels).append(" x ").append(dm.heightPixels).append("  •  ").append(dm.densityDpi).append(" dpi\n\n");
            s.append("Google Maps  ").append(version("com.google.android.apps.maps"))
             .append("\nMaps Go  ").append(version("com.google.android.apps.mapslite"))
             .append("\nDịch vụ Google Play  ").append(version("com.google.android.gms"))
             .append("\nCH Play  ").append(version("com.android.vending"))
             .append("\nWebView  ").append(version("com.google.android.webview")).append("\n\n");
            s.append(heavy(am));
            StringBuilder tw=new StringBuilder();
            for(Map.Entry<String,String> e:new TreeMap<>(properties()).entrySet()){
                String k=e.getKey().toLowerCase(Locale.ROOT);
                if((k.contains("mcu") || k.startsWith("ro.tw.") || k.startsWith("persist.tw.") || k.startsWith("tw.")) && !k.matches(".*(imei|serial|mac|uuid|vin|sn).*"))
                    tw.append(e.getKey()).append(" = ").append(e.getValue()).append('\n');
            }
            s.append("\nTopway / MCU\n").append(tw.length()==0?"không đọc được":tw);
            return ()->show("Thông số máy  •  chụp hết trang này",s.toString());
        });
    }
    /** Ghi thử 16 MB vào vùng đệm riêng của ứng dụng rồi xóa ngay. */
    String writeSpeed(){
        File f=new File(getCacheDir(),"speed.tmp");
        try{
            if(getCacheDir().getUsableSpace()<(200L<<20))return "bỏ qua vì bộ nhớ gần đầy";
            byte[] b=new byte[1<<20];new Random(1).nextBytes(b);
            long t=System.nanoTime();
            try(FileOutputStream o=new FileOutputStream(f)){for(int i=0;i<16;i++)o.write(b);o.getFD().sync();}
            return Math.round(16e9/(System.nanoTime()-t))+" MB/giây";
        }catch(Exception e){return "không đo được";}
        finally{f.delete();}
    }
    /** Các tiến trình có dịch vụ đang chạy, xếp theo RAM. Android mới hơn 7 chỉ trả về chính ứng dụng này. */
    @SuppressWarnings("deprecation")
    static String heavy(ActivityManager am){
        try{
            Map<Integer,String> procs=new LinkedHashMap<>();
            for(ActivityManager.RunningServiceInfo x:am.getRunningServices(500))if(x.pid>0)procs.put(x.pid,x.process);
            if(procs.isEmpty())return "Ứng dụng chạy nền  không đọc được\n";
            int[] pids=new int[procs.size()];int n=0;for(int p:procs.keySet())pids[n++]=p;
            Debug.MemoryInfo[] mem=am.getProcessMemoryInfo(pids);
            Integer[] order=new Integer[n];long total=0;
            for(int i=0;i<n;i++){order[i]=i;total+=mem[i].getTotalPss();}
            Arrays.sort(order,(a,b)->Integer.compare(mem[b].getTotalPss(),mem[a].getTotalPss()));
            StringBuilder s=new StringBuilder("Chạy nền  "+n+" tiến trình  •  khoảng "+total/1024+" MB\n");
            for(int i=0;i<Math.min(10,n);i++)s.append("  ").append(mem[order[i]].getTotalPss()/1024).append(" MB  ").append(procs.get(pids[order[i]])).append('\n');
            return s.toString();
        }catch(Exception e){return "Ứng dụng chạy nền  không đọc được\n";}
    }
}
