package com.odilia.dialer;
import android.os.SystemClock;
/** Process-local opt-in only. A killed/restarted app never silently restarts dialing. */
final class AutoSession {
 static boolean armed=false;
 static long anchor=-1;
 static void start(){armed=true;anchor=-1;}
 static void resumeAfterDelay(){armed=true;anchor=SystemClock.elapsedRealtime();}
 static void stop(){armed=false;anchor=-1;}
 static void disconnected(){if(armed)anchor=SystemClock.elapsedRealtime();}
 static long remaining(long now,int delaySeconds){return anchor<0?0:Math.max(0,anchor+delaySeconds*1000L-now);}
}
