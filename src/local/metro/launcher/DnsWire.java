package local.metro.launcher;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;

/** Small, bounded DNS/UDP packet codec. No Android APIs, sockets, or logging. */
final class DnsWire {
    static final String BLOCKED_HOST="ters-sgai1.us-west-2.aiv-delivery.net";
    static final class Question {
        final String name; final int type,clazz;
        Question(String n,int t,int c){name=n;type=t;clazz=c;}
    }
    static final class Packet {
        final boolean ipv6; final byte[] source,destination,dns; final int sourcePort;
        Packet(boolean v,byte[] s,byte[] d,int p,byte[] q){ipv6=v;source=s;destination=d;sourcePort=p;dns=q;}
    }
    static int u16(byte[] b,int i){return ((b[i]&255)<<8)|(b[i+1]&255);}
    static void put16(byte[] b,int i,int value){b[i]=(byte)(value>>>8);b[i+1]=(byte)value;}
    static Packet parsePacket(byte[] b,int length){
        if(length<20 || length>b.length)return null;
        int version=(b[0]&255)>>>4,offset,total;
        byte[] source,destination;
        if(version==4){
            offset=(b[0]&15)*4;total=u16(b,2);
            if(offset<20 || total>length || total<offset+8 || (b[9]&255)!=17 || (u16(b,6)&0x3fff)!=0)return null;
            source=Arrays.copyOfRange(b,12,16);destination=Arrays.copyOfRange(b,16,20);
        }else if(version==6){
            if(length<48 || (b[6]&255)!=17)return null;
            offset=40;total=40+u16(b,4);
            if(total>length || total<48)return null;
            source=Arrays.copyOfRange(b,8,24);destination=Arrays.copyOfRange(b,24,40);
        }else return null;
        int udpLength=u16(b,offset+4);
        if(u16(b,offset+2)!=53 || u16(b,offset)==0 || udpLength<20 || offset+udpLength!=total)return null;
        byte[] dns=Arrays.copyOfRange(b,offset+8,total);
        if((u16(dns,2)&0xf800)!=0 || question(dns)==null)return null;
        return new Packet(version==6,source,destination,u16(b,offset),dns);
    }
    static Question question(byte[] dns){
        if(dns.length<17 || u16(dns,4)!=1)return null;
        int cursor=12,end=-1,jumps=0;StringBuilder name=new StringBuilder();
        boolean[] visited=new boolean[dns.length];boolean terminated=false;
        while(cursor<dns.length && jumps++<128){
            if(visited[cursor])return null;visited[cursor]=true;
            int count=dns[cursor++]&255;
            if(count==0){if(end<0)end=cursor;terminated=true;break;}
            if((count&0xc0)==0xc0){
                if(cursor>=dns.length)return null;
                if(end<0)end=cursor+1;
                cursor=((count&63)<<8)|(dns[cursor]&255);
                if(cursor<12 || cursor>=dns.length)return null;
                continue;
            }
            if(count>63 || cursor+count>dns.length)return null;
            if(name.length()!=0)name.append('.');
            for(int i=0;i<count;i++){int ch=dns[cursor++]&255;if(ch<33 || ch>126 || ch=='.')return null;name.append((char)ch);}
            if(name.length()>253)return null;
        }
        if(!terminated || end<0 || cursor>dns.length || jumps>=128 || end+4>dns.length)return null;
        return new Question(name.toString().toLowerCase(Locale.ROOT),u16(dns,end),u16(dns,end+2));
    }
    static boolean blocked(Question q){return q!=null && q.clazz==1 && q.name.equals(BLOCKED_HOST);}
    static byte[] query(String host,int type,int id){
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] header=new byte[12];put16(header,0,id);put16(header,2,0x0100);put16(header,4,1);out.write(header,0,header.length);
        writeQuestion(out,new Question(host,type,1));return out.toByteArray();
    }
    private static void writeQuestion(ByteArrayOutputStream out,Question q){
        if(!q.name.isEmpty())for(String label:q.name.split("\\.")){byte[] bytes=label.getBytes(StandardCharsets.US_ASCII);out.write(bytes.length);out.write(bytes,0,bytes.length);}
        out.write(0);out.write(q.type>>>8);out.write(q.type);out.write(q.clazz>>>8);out.write(q.clazz);
    }
    static byte[] answer(byte[] query,boolean block){
        Question q=question(query);if(q==null)return null;
        byte[] header=new byte[12];header[0]=query[0];header[1]=query[1];
        put16(header,2,0x8080|(u16(query,2)&0x0110)|(block?0:2));put16(header,4,1);
        int dataLength=block && q.clazz==1?(q.type==1?4:q.type==28?16:0):0;
        put16(header,6,dataLength==0?0:1);
        ByteArrayOutputStream out=new ByteArrayOutputStream();out.write(header,0,header.length);writeQuestion(out,q);
        if(dataLength!=0){
            byte[] rr=new byte[12+dataLength];rr[0]=(byte)0xc0;rr[1]=12;put16(rr,2,q.type);put16(rr,4,1);rr[9]=10;put16(rr,10,dataLength);out.write(rr,0,rr.length);
        }
        return out.toByteArray();
    }
    static boolean validAnswer(byte[] query,byte[] answer){
        if(answer.length<12 || (u16(answer,2)&0x8000)==0 || u16(query,0)!=u16(answer,0))return false;
        Question a=question(query),b=question(answer);
        return a!=null && b!=null && a.name.equals(b.name) && a.type==b.type && a.clazz==b.clazz;
    }
    static byte[] reply(Packet q,byte[] dns){
        int offset=q.ipv6?40:20,udpLength=8+dns.length;
        if(dns.length>32700)throw new IllegalArgumentException("DNS response too large");
        byte[] b=new byte[offset+udpLength];
        b[0]=(byte)(q.ipv6?0x60:0x45);
        if(q.ipv6){put16(b,4,udpLength);b[6]=17;b[7]=64;System.arraycopy(q.destination,0,b,8,16);System.arraycopy(q.source,0,b,24,16);}
        else{put16(b,2,b.length);b[8]=64;b[9]=17;System.arraycopy(q.destination,0,b,12,4);System.arraycopy(q.source,0,b,16,4);put16(b,10,checksum(b,0,20,0));}
        put16(b,offset,53);put16(b,offset+2,q.sourcePort);put16(b,offset+4,udpLength);System.arraycopy(dns,0,b,offset+8,dns.length);
        int sum=sum(b,q.ipv6?8:12,q.ipv6?32:8,0)+17+udpLength;
        int check=checksum(b,offset,udpLength,sum);put16(b,offset+6,check==0?65535:check);return b;
    }
    static int sum(byte[] b,int offset,int length,int seed){int n=seed;for(int i=0;i<length;i+=2)n+=((b[offset+i]&255)<<8)|(i+1<length?(b[offset+i+1]&255):0);return n;}
    static int checksum(byte[] b,int offset,int length,int seed){int n=sum(b,offset,length,seed);while((n>>>16)!=0)n=(n&65535)+(n>>>16);return (~n)&65535;}
}
