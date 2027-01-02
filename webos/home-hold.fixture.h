#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <time.h>
#include <assert.h>
#include <signal.h>
#include <sys/stat.h>
#include <fcntl.h>
#include <unistd.h>
#include <errno.h>
#include <string.h>
#include <stdarg.h>
/* Used only in the synthetic Windows test harness. */
#ifdef NDEBUG
#error tests require assertions
#endif
typedef unsigned int nfds_t;
struct pollfd {int fd,events,revents;};
#define POLLIN 1
#define POLLHUP 2
#define POLLERR 4
#define POLLNVAL 8
#define _IOC_READ 0x40u
#define _IOC(a,b,c,d) ((unsigned long)(a)<<24|(unsigned long)(c)<<16|(d))
#define _IOR(a,b,c) _IOC(_IOC_READ,a,b,sizeof(c))
#define _IOW(a,b,c) _IOC(2,a,b,sizeof(c))
#define LOCK_EX 1
#define LOCK_NB 2
#define SIGPIPE SIGINT
#define SIGSTOP SIGINT
#define O_CLOEXEC 0
#define O_NONBLOCK 0
#define O_ACCMODE 3
#define F_GETFL 1
#define F_SETFL 2
#define fcntl(...) (-1)
#define S_ISSOCK(x) 0
#define fstat(fd,info) (memset((info),0,sizeof(*(info))),0)
#define cytv_generation_read(...) 0
#define cytv_generation_loosened() 0
#define cytv_generation_token(...) 0
#define cytv_generation_publish() 0
