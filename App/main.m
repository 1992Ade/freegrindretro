#import "FG.h"
#import <signal.h>
#import <execinfo.h>
#import <fcntl.h>
#import <unistd.h>
#import <mach-o/dyld.h>

// Crash guard: records uncaught Objective-C exceptions (crash.txt) and fatal
// signals such as a bad memory access (signal.txt), both shown at the next
// launch, and counts launches that did not survive, so a crash loop can
// recover (see FGAppDelegate).
static NSString *FGDataDir(void) {
	return [NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, YES).firstObject
		stringByAppendingPathComponent:@"FreeGrindRetro"];
}

static volatile sig_atomic_t FGExceptionRecorded;
static char FGSignalPath[1024];
static char FGSignalHeader[128];
static char FGSignalStack[64 * 1024];

static void FGExceptionHandler(NSException *exception) {
	FGExceptionRecorded = 1;   // the abort() that follows is not another crash
	NSString *text = [NSString stringWithFormat:@"%@: %@\n\n%@", exception.name, exception.reason,
		[exception.callStackSymbols componentsJoinedByString:@"\n"]];
	[text writeToFile:[FGDataDir() stringByAppendingPathComponent:@"crash.txt"] atomically:YES encoding:NSUTF8StringEncoding error:nil];
}

static void FGWrite(int fd, const char *text) { (void)!write(fd, text, strlen(text)); }

// Only calls that are safe inside a signal handler: no Objective-C, no malloc.
static void FGSignalHandler(int sig, siginfo_t *info, void *context) {
	signal(sig, SIG_DFL);
	if (!FGExceptionRecorded) {
		int fd = open(FGSignalPath, O_WRONLY | O_CREAT | O_TRUNC, 0644);
		if (fd >= 0) {
			FGWrite(fd, sig == SIGSEGV ? "SIGSEGV" : sig == SIGBUS ? "SIGBUS" : sig == SIGILL ? "SIGILL"
				: sig == SIGTRAP ? "SIGTRAP" : sig == SIGFPE ? "SIGFPE" : "SIGABRT");
			FGWrite(fd, FGSignalHeader);
			void *frames[40];
			int n = backtrace(frames, 40);
			backtrace_symbols_fd(frames, n, fd);
			close(fd);
		}
	}
	raise(sig);   // iOS still writes its own report
}

static void FGInstallCrashGuard(void) {
	[[NSFileManager defaultManager] createDirectoryAtPath:FGDataDir() withIntermediateDirectories:YES attributes:nil error:nil];
	strlcpy(FGSignalPath, [FGDataDir() stringByAppendingPathComponent:@"signal.txt"].fileSystemRepresentation, sizeof(FGSignalPath));
	snprintf(FGSignalHeader, sizeof(FGSignalHeader), " (app loaded at %p)\n\n", (const void *)_dyld_get_image_header(0));
	NSSetUncaughtExceptionHandler(&FGExceptionHandler);

	void *warm[1];
	backtrace(warm, 1);   // loads what backtrace() needs before any crash
	stack_t stack = {0};
	stack.ss_sp = FGSignalStack;
	stack.ss_size = sizeof(FGSignalStack);
	sigaltstack(&stack, NULL);
	struct sigaction action;
	memset(&action, 0, sizeof(action));
	action.sa_sigaction = FGSignalHandler;
	action.sa_flags = SA_SIGINFO | SA_ONSTACK;
	sigemptyset(&action.sa_mask);
	const int fatal[] = {SIGSEGV, SIGBUS, SIGILL, SIGTRAP, SIGFPE, SIGABRT};
	for (size_t i = 0; i < sizeof(fatal) / sizeof(fatal[0]); i++) sigaction(fatal[i], &action, NULL);

	// A connection closed by the network while the app was suspended must not
	// end the app (SIGPIPE does so by default, without any crash report).
	signal(SIGPIPE, SIG_IGN);
}

int main(int argc, char *argv[]) {
	@autoreleasepool {
		FGInstallCrashGuard();
		NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
		[d setInteger:[d integerForKey:@"fg.unfinishedLaunches"] + 1 forKey:@"fg.unfinishedLaunches"];
		[d synchronize];
		return UIApplicationMain(argc, argv, nil, NSStringFromClass([FGAppDelegate class]));
	}
}
