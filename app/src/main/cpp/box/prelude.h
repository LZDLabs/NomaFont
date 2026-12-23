R"NOMA(
typedef __builtin_va_list va_list;
#define va_start __builtin_va_start
#define va_arg __builtin_va_arg
#define va_copy __builtin_va_copy
#define va_end __builtin_va_end
typedef unsigned long size_t; typedef long ptrdiff_t; typedef __WCHAR_TYPE__ wchar_t;
#define NULL ((void *)0)
#define offsetof(t, f) __builtin_offsetof(t, f)
#define bool _Bool
#define true 1
#define false 0
#define FLT_EPSILON 1.19209290e-07F
#define FLT_MIN 1.17549435e-38F
#define FLT_MAX 3.40282347e+38F
#define FLT_DIG 6
#define DBL_EPSILON 2.2204460492503131e-16
#define DBL_MIN 2.2250738585072014e-308
#define DBL_MAX 1.7976931348623157e+308
#define DBL_DIG 15
typedef signed char int8_t; typedef unsigned char uint8_t; typedef short int16_t; typedef unsigned short uint16_t;
typedef int int32_t; typedef unsigned int uint32_t; typedef long int64_t; typedef unsigned long uint64_t;
typedef long intptr_t; typedef unsigned long uintptr_t; typedef long intmax_t; typedef unsigned long uintmax_t;
typedef long ssize_t; typedef long off_t; typedef long time_t; typedef long clock_t; typedef long suseconds_t; typedef int pid_t;
#define CHAR_BIT 8
#define SCHAR_MIN (-128)
#define SCHAR_MAX 127
#define UCHAR_MAX 255
#define CHAR_MIN ((char)-1 < 0 ? -128 : 0)
#define CHAR_MAX ((char)-1 < 0 ? 127 : 255)
#define SHRT_MIN (-32768)
#define SHRT_MAX 32767
#define USHRT_MAX 65535
#define INT_MAX 2147483647
#define INT_MIN (-INT_MAX - 1)
#define UINT_MAX 4294967295U
#define LONG_MAX 9223372036854775807L
#define LONG_MIN (-LONG_MAX - 1L)
#define ULONG_MAX 18446744073709551615UL
#define LLONG_MAX 9223372036854775807LL
#define LLONG_MIN (-LLONG_MAX - 1LL)
#define ULLONG_MAX 18446744073709551615ULL
#define INT8_MIN SCHAR_MIN
#define INT8_MAX SCHAR_MAX
#define UINT8_MAX UCHAR_MAX
#define INT16_MIN SHRT_MIN
#define INT16_MAX SHRT_MAX
#define UINT16_MAX USHRT_MAX
#define INT32_MIN INT_MIN
#define INT32_MAX INT_MAX
#define UINT32_MAX UINT_MAX
#define INT64_MIN LONG_MIN
#define INT64_MAX LONG_MAX
#define UINT64_MAX ULONG_MAX
#define SIZE_MAX ULONG_MAX
#define PRId64 "ld"
#define PRIi64 "li"
#define PRIu64 "lu"
#define PRIx64 "lx"
#define PRId32 "d"
#define PRIu32 "u"
#define PRIx32 "x"
#define PATH_MAX 4096
typedef struct NomaFile FILE;
extern FILE *stdin, *stdout, *stderr;
#define EOF (-1)
#define BUFSIZ 1024
#define SEEK_SET 0
#define SEEK_CUR 1
#define SEEK_END 2
int printf(const char *, ...); int fprintf(FILE *, const char *, ...); int sprintf(char *, const char *, ...);
int snprintf(char *, size_t, const char *, ...); int vprintf(const char *, va_list); int vfprintf(FILE *, const char *, va_list);
int vsprintf(char *, const char *, va_list); int vsnprintf(char *, size_t, const char *, va_list);
int scanf(const char *, ...); int sscanf(const char *, const char *, ...); int fscanf(FILE *, const char *, ...);
int puts(const char *); int putchar(int); int putc(int, FILE *); int fputc(int, FILE *); int fputs(const char *, FILE *);
int getchar(void); int getc(FILE *); int fgetc(FILE *); int ungetc(int, FILE *); char *fgets(char *, int, FILE *);
FILE *fopen(const char *, const char *); int fclose(FILE *); int fflush(FILE *); int feof(FILE *); int ferror(FILE *);
size_t fread(void *, size_t, size_t, FILE *); size_t fwrite(const void *, size_t, size_t, FILE *);
int fseek(FILE *, long, int); long ftell(FILE *); void rewind(FILE *); void perror(const char *);
int setvbuf(FILE *, char *, int, size_t); long getline(char **, size_t *, FILE *);
#define EXIT_SUCCESS 0
#define EXIT_FAILURE 1
#define RAND_MAX 2147483647
typedef struct { int quot, rem; } div_t; typedef struct { long quot, rem; } ldiv_t;
void *malloc(size_t); void *calloc(size_t, size_t); void *realloc(void *, size_t); void free(void *);
void exit(int); void abort(void); int atexit(void (*)(void)); char *getenv(const char *);
int atoi(const char *); long atol(const char *); long long atoll(const char *); double atof(const char *);
long strtol(const char *, char **, int); unsigned long strtoul(const char *, char **, int); double strtod(const char *, char **);
long long strtoll(const char *, char **, int); unsigned long long strtoull(const char *, char **, int); float strtof(const char *, char **);
int rand(void); void srand(unsigned); int abs(int); long labs(long); long long llabs(long long); div_t div(int, int); ldiv_t ldiv(long, long);
void qsort(void *, size_t, size_t, int (*)(const void *, const void *));
void *bsearch(const void *, const void *, size_t, size_t, int (*)(const void *, const void *));
void *memcpy(void *, const void *, size_t); void *memmove(void *, const void *, size_t); void *memset(void *, int, size_t);
int memcmp(const void *, const void *, size_t); void *memchr(const void *, int, size_t);
size_t strlen(const char *); size_t strnlen(const char *, size_t); char *strcpy(char *, const char *); char *strncpy(char *, const char *, size_t);
char *strcat(char *, const char *); char *strncat(char *, const char *, size_t); int strcmp(const char *, const char *);
int strncmp(const char *, const char *, size_t); int strcasecmp(const char *, const char *); int strncasecmp(const char *, const char *, size_t);
char *strchr(const char *, int); char *strrchr(const char *, int); char *strstr(const char *, const char *); char *strpbrk(const char *, const char *);
size_t strspn(const char *, const char *); size_t strcspn(const char *, const char *); char *strtok(char *, const char *);
char *strtok_r(char *, const char *, char **); char *strdup(const char *); char *strndup(const char *, size_t); char *strerror(int);
int isalpha(int); int isdigit(int); int isalnum(int); int isspace(int); int isupper(int); int islower(int); int ispunct(int);
int isprint(int); int isgraph(int); int iscntrl(int); int isxdigit(int); int toupper(int); int tolower(int);
#define M_PI 3.14159265358979323846
#define M_PI_2 1.57079632679489661923
#define M_E 2.7182818284590452354
#define M_SQRT2 1.41421356237309504880
#define HUGE_VAL (1e308 * 10)
#define INFINITY ((float)HUGE_VAL)
#define NAN ((float)(INFINITY - INFINITY))
#define isnan(x) ((x) != (x))
#define isinf(x) ((x) == HUGE_VAL || (x) == -HUGE_VAL)
double sqrt(double); double cbrt(double); double pow(double, double); double exp(double); double exp2(double); double log(double); double log2(double); double log10(double);
double sin(double); double cos(double); double tan(double); double asin(double); double acos(double); double atan(double); double atan2(double, double);
double sinh(double); double cosh(double); double tanh(double); double floor(double); double ceil(double); double round(double); double trunc(double);
double fabs(double); double fmod(double, double); double fmax(double, double); double fmin(double, double); double hypot(double, double);
double modf(double, double *); double frexp(double, int *); double ldexp(double, int); long lround(double); double tgamma(double);
float sqrtf(float); float powf(float, float); float sinf(float); float cosf(float); float tanf(float); float fabsf(float); float floorf(float); float ceilf(float);
float roundf(float); float fmodf(float, float); float expf(float); float logf(float); float fmaxf(float, float); float fminf(float, float);
struct tm { int tm_sec, tm_min, tm_hour, tm_mday, tm_mon, tm_year, tm_wday, tm_yday, tm_isdst; long tm_gmtoff; const char *tm_zone; };
struct timespec { time_t tv_sec; long tv_nsec; }; struct timeval { time_t tv_sec; suseconds_t tv_usec; };
#define CLOCKS_PER_SEC 1000000
#define CLOCK_REALTIME 0
#define CLOCK_MONOTONIC 1
time_t time(time_t *); clock_t clock(void); double difftime(time_t, time_t); time_t mktime(struct tm *); struct tm *localtime(const time_t *);
struct tm *gmtime(const time_t *); size_t strftime(char *, size_t, const char *, const struct tm *); char *ctime(const time_t *); char *asctime(const struct tm *);
int nanosleep(const struct timespec *, struct timespec *); int clock_gettime(int, struct timespec *); int gettimeofday(struct timeval *, void *);
unsigned sleep(unsigned); int usleep(unsigned); pid_t getpid(void);
char *setlocale(int, const char *);
#define LC_ALL 6
int *__errno(void);
#define errno (*__errno())
#define ENOENT 2
#define ENOMEM 12
#define EINVAL 22
#define EDOM 33
#define ERANGE 34
void __noma_assert(const char *, const char *, int);
#define assert(e) ((e) ? (void)0 : __noma_assert(#e, __func__, __LINE__))
#line 1 "programa.c"
)NOMA"
