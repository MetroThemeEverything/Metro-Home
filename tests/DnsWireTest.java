package local.metro.launcher;
import java.util.Arrays;
public final class DnsWireTest {
 static int checks;
 static void check(boolean ok,String message){checks++;if(!ok)throw new AssertionError(message);}
 static byte[] hex(String value){byte[] result=new byte[value.length()/2];for(int i=0;i<result.length;i++)result[i]=(byte)Integer.parseInt(value.substring(i*2,i*2+2),16);return result;}
 static byte[] frame(byte[] dns,boolean ipv6){
  int start=ipv6?40:20;byte[] b=new byte[start+8+dns.length];b[0]=(byte)(ipv6?0x60:0x45);
  if(ipv6){DnsWire.put16(b,4,b.length-40);b[6]=17;b[7]=64;b[8]=(byte)0xfd;b[23]=1;b[24]=(byte)0xfd;b[39]=2;}
  else{DnsWire.put16(b,2,b.length);b[9]=17;b[12]=10;b[15]=1;b[16]=10;b[19]=2;}
  DnsWire.put16(b,start,53001);DnsWire.put16(b,start+2,53);DnsWire.put16(b,start+4,8+dns.length);System.arraycopy(dns,0,b,start+8,dns.length);return b;
 }
 public static void main(String[] args){
  byte[] q=DnsWire.query(DnsWire.BLOCKED_HOST.toUpperCase(),1,0x1234);
  DnsWire.Question question=DnsWire.question(q);
  check(question!=null && DnsWire.blocked(question),"case-insensitive exact host");
  check(!DnsWire.blocked(DnsWire.question(DnsWire.query("other."+DnsWire.BLOCKED_HOST,1,1))),"no unintended subdomain matching");
  check(!DnsWire.blocked(DnsWire.question(DnsWire.query("example.com",1,1))),"ordinary domain remains allowed");
  byte[] a=DnsWire.answer(q,true);
  check(DnsWire.validAnswer(q,a),"valid block answer");check(DnsWire.u16(a,6)==1,"one A answer");
  check(Arrays.equals(Arrays.copyOfRange(a,a.length-4,a.length),new byte[4]),"A returns 0.0.0.0");
  check((DnsWire.u16(a,2)&0x20)==0,"no false DNSSEC authenticated flag");
  check(!DnsWire.validAnswer(DnsWire.query("example.com",1,0x1234),a),"reject wrong question");
  check(!DnsWire.validAnswer(DnsWire.query(DnsWire.BLOCKED_HOST,1,0x4321),a),"reject wrong transaction ID");
  byte[] aaaa=DnsWire.answer(DnsWire.query(DnsWire.BLOCKED_HOST,28,5),true);
  check(Arrays.equals(Arrays.copyOfRange(aaaa,aaaa.length-16,aaaa.length),new byte[16]),"AAAA returns ::");
  byte[] https=DnsWire.answer(DnsWire.query(DnsWire.BLOCKED_HOST,65,6),true);
  check(DnsWire.u16(https,6)==0 && (DnsWire.u16(https,2)&15)==0,"other types receive NODATA");
  check((DnsWire.u16(DnsWire.answer(q,false),2)&15)==2,"upstream failure returns SERVFAIL");
  for(boolean ipv6:new boolean[]{false,true}){
   byte[] f=frame(q,ipv6);DnsWire.Packet p=DnsWire.parsePacket(f,f.length);
   check(p!=null && p.ipv6==ipv6 && p.sourcePort==53001,"parse UDP query");
   byte[] reply=DnsWire.reply(p,a);int off=ipv6?40:20;
   check(DnsWire.u16(reply,off)==53 && DnsWire.u16(reply,off+2)==53001,"reply swaps UDP ports");
   check(Arrays.equals(Arrays.copyOfRange(reply,ipv6?8:12,ipv6?24:16),p.destination),"reply swaps addresses");
   check(Arrays.equals(Arrays.copyOfRange(reply,off+8,reply.length),a),"reply contains exact DNS response");
   int seed=DnsWire.sum(reply,ipv6?8:12,ipv6?32:8,0)+17+reply.length-off;
   check(DnsWire.checksum(reply,off,reply.length-off,seed)==0,"valid UDP pseudo-header checksum");
   if(!ipv6)check(DnsWire.checksum(reply,0,20,0)==0,"valid IPv4 header checksum");
   DnsWire.put16(f,off+4,65535);check(DnsWire.parsePacket(f,f.length)==null,"reject invalid UDP length");
  }
  byte[] fragment=frame(q,false);fragment[6]=0x20;check(DnsWire.parsePacket(fragment,fragment.length)==null,"reject fragmented IPv4");
  byte[] truncated=Arrays.copyOf(q,14);check(DnsWire.question(truncated)==null,"reject truncated QNAME");
  byte[] loop=Arrays.copyOf(q,q.length);loop[12]=(byte)0xc0;loop[13]=12;check(DnsWire.question(loop)==null,"reject compression cycle");
  byte[] longLabel=Arrays.copyOf(q,q.length);longLabel[12]=64;check(DnsWire.question(longLabel)==null,"reject oversized label");
  byte[] twoQuestions=Arrays.copyOf(q,q.length);twoQuestions[5]=2;check(DnsWire.question(twoQuestions)==null,"reject ambiguous multi-question packet");
  check(DnsWire.checksum(hex("450000730000400040110000c0a80001c0a800c7"),0,20,0)==0xb861,"known IPv4 checksum vector");
  System.out.println("Passed "+checks+" DNS packet checks");
 }
}
