#import <AppKit/AppKit.h>
#import <objc/runtime.h>
static void (*orig_setTitle)(id, SEL, NSString *);
static void fixed_setTitle(id self, SEL _cmd, NSString *title) {
    if ([title isEqualToString:@"Horizon"]) title = @"Minecraft";
    [@"/tmp/titlefix-title.txt"  writeToFile:title atomically:YES encoding:NSUTF8StringEncoding error:nil];
    orig_setTitle(self, _cmd, title);
}
__attribute__((constructor))
static void titlefix_init(void) {
    [@"/tmp/titlefix-loaded" writeToFile:@"ok" atomically:YES encoding:NSUTF8StringEncoding error:nil];
    Method m = class_getInstanceMethod([NSWindow class], @selector(setTitle:));
    if (m) {
        orig_setTitle = (void (*)(id, SEL, NSString *))method_getImplementation(m);
        method_setImplementation(m, (IMP)fixed_setTitle);
    }
}
