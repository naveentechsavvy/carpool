# ML Kit text recognition: the plugin references the optional Chinese, Devanagari,
# Japanese and Korean recognisers. We only ship the Latin model (number plates),
# so tell R8 those classes are intentionally absent.
-dontwarn com.google.mlkit.vision.text.chinese.**
-dontwarn com.google.mlkit.vision.text.devanagari.**
-dontwarn com.google.mlkit.vision.text.japanese.**
-dontwarn com.google.mlkit.vision.text.korean.**
