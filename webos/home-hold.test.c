/* Host-only synthetic tests. The runner copies the shipped gesture and clock
 * code into gesture.h, with the release filter and a fake wall clock. */
#include <assert.h>
#include <stdio.h>
#include <string.h>
#include <time.h>
#ifdef NDEBUG
#error Synthetic tests require assertions
#endif
#include "filter.h"
static uint64_t fake_now;
static int fake_wall(int clock, struct timespec *ts) {
 (void)clock;
 ts->tv_sec=1700000000 + fake_now/1000;
 ts->tv_nsec=fake_now%1000*1000000;
 return 0;
}
#define clock_gettime fake_wall
#ifndef CLOCK_REALTIME
#define CLOCK_REALTIME 0
#endif
#include "gesture.h"

static struct simply_press p;
static struct filter f;
static enum event_clock source;
static int taps, holds, stops;
static void reset(void) {
 p=(struct simply_press){0};
 f=(struct filter){0};
 source=INVALID_TIME;
 taps=holds=stops=0;
 simply_command(&p,'H');
}
static void deliver(const char *s) {
 if(!s)return;
 if(!strcmp(s,"HOME\n"))taps++;
 else {assert(!strcmp(s,"HOME_HOLD\n"));holds++;}
}
static int edge(int value,uint64_t stamp,uint64_t receipt) {
 struct ev key={stamp/1000,stamp%1000*1000,1,773,value};
 fake_now=receipt;
 int action=timed_home(&f,&source,&key,NULL,receipt);
 if(action==RELEASE)stops++;
 else if(action!=PASS)deliver(simply_edge(&p,action,value,source,f.last,receipt));
 return action;
}
int main(void) {
 for(int n=1;n<=1200;n++) {
  reset();
  edge(1,1000,1000);
  assert(!taps && !holds);
  if(n>200)edge(2,1200,1200);
  for(int t=50;t<n;t+=50)deliver(simply_timeout(&p,1000+t));
  edge(0,1000+n,1000+n);
  deliver(simply_timeout(&p,3500));
  assert(taps==(n<550) && holds==(n>=550) && !stops);
 }
 reset();
 edge(1,1000,1000);
 deliver(simply_timeout(&p,1549));
 assert(!taps&&!holds);
 deliver(simply_timeout(&p,1550));
 assert(holds==1&&!taps);
 edge(2,1800,1800);
 edge(0,1900,1900);
 assert(holds==1&&!taps);
 reset(); /* Release queued behind a stalled poll: use edge timestamps. */
 edge(1,1000,1000);edge(0,1510,1900);
 assert(taps==1&&!holds);
 reset(); /* Batched release with a long press, including wall timestamps. */
 edge(1,1000,1900);edge(0,1750,1900);
 assert(holds==1&&!taps);
 reset();
 edge(1,1700000001000ULL,1900);edge(0,1700000001600ULL,1900);
 assert(holds==1&&!taps);
 reset(); /* Clock change must not make a short tap look like a long one. */
 edge(1,1000,1000);edge(0,1700000001100ULL,1100);
 assert(taps==1&&!holds);
 reset();
 edge(1,0,1000);edge(0,0,1551);
 assert(holds==1&&!taps);
 reset(); /* Emergency stop is still owned by the upstream filter. */
 for(int i=0;i<3;i++) {
  edge(1,1000+i*300,1000+i*300);
  edge(0,1100+i*300,1100+i*300);
 }
 assert(stops==1 && taps==2 && !holds);
 for(const char *cancel="DEThQ";*cancel;cancel++) {
  reset();edge(1,1000,1000);simply_command(&p,*cancel);
  deliver(simply_timeout(&p,1700));edge(0,1800,1800);
  assert(!taps&&!holds&&!stops);
 }
 reset();simply_command(&p,'h');
 edge(1,1000,1000);assert(taps==1);edge(0,1900,1900);
 assert(taps==1&&!holds);
 reset();f.disabled=1;
 assert(edge(1,1000,1000)==PASS&&edge(0,1800,1800)==PASS);
 assert(!taps&&!holds);
 struct filter ir={0};enum event_clock irClock=INVALID_TIME;
 uint64_t down=0;
 struct ev irKey={1,0,1,773,1};
 assert(timed_home(&ir,&irClock,&irKey,&down,1000)==OPEN_HOME);
 assert(!p.pending);
 puts("PASS: 1200 durations, release backstop, repeats, clock domains, triple stop, cancellation, pass-through");
}
