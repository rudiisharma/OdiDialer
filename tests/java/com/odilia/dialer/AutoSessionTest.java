package com.odilia.dialer;
import android.os.SystemClock;
public class AutoSessionTest {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 public static void main(String[] args){
  check(!AutoSession.armed,"never auto-start on process launch");
  AutoSession.start();check(AutoSession.armed&&AutoSession.remaining(5000,10)==0,"first call immediately");
  SystemClock.now=8000;AutoSession.disconnected();
  check(AutoSession.remaining(8000,10)==10000,"10-second delay anchored at disconnect");
  check(AutoSession.remaining(12500,10)==5500,"elapsed countdown");
  check(AutoSession.remaining(18000,10)==0,"next call eligible exactly at delay");
  check(AutoSession.remaining(18000,20)==10000,"new admin delay takes effect");
  AutoSession.stop();check(!AutoSession.armed,"AUX/stop disarms countdown");
  SystemClock.now=30000;AutoSession.disconnected();check(!AutoSession.armed&&AutoSession.anchor==-1,"disconnect during pause cannot re-arm");
  SystemClock.now=40000;AutoSession.resumeAfterDelay();check(AutoSession.armed&&AutoSession.remaining(40000,10)==10000,"AUX resume uses fresh countdown");
  AutoSession.stop();check(!AutoSession.armed,"manual stop");
  System.out.println("AutoSession timing: 9 checks passed");
 }
}
