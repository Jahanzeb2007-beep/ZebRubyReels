#include <jni.h>
#include <random>
// 0 lemon, 1 cherry, 2 bell, 3 crown, 4 ruby, 5 seven. Chances are out of 10000.
static const int PAY[6] = {2,3,5,10,20,50};
static const int BASE[6] = {1200,800,400,160,40,10};
static void odds(long long day, int o[6]) {   // same for every player, shown on the rules screen
  std::mt19937 g((unsigned)day);
  for (int i = 0; i < 6; i++) o[i] = BASE[i] * (975 + (int)(g() % 26)) / 1000;
}
#define FN(t,n) extern "C" JNIEXPORT t JNICALL Java_com_zeb_rubyreels_GameView_##n
FN(jint, chance)(JNIEnv*, jclass, jlong day, jint i) { int o[6]; odds(day, o); return o[i]; }
FN(jint, pay)(JNIEnv*, jclass, jint i) { return PAY[i]; }
FN(jint, spin)(JNIEnv*, jclass, jlong day) {   // winning symbol, or -1
  static std::random_device rd;
  int o[6]; odds(day, o);
  int r = std::uniform_int_distribution<int>(0, 9999)(rd);
  for (int i = 0; i < 6; i++) if ((r -= o[i]) < 0) return i;
  return -1;
}
