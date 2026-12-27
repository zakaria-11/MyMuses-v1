import pathlib, sys
s=pathlib.Path('app/src/main/java/id/jek/museng/MainActivity.java').read_text()
checks={
 'dialogScroll buram+clip': 'sv.setBackgroundColor(opaque(pal.surface))' in s and 'sv.setClipChildren(true)' in s,
 'semua dialog scroll lewat dialogScroll': s.count('new NestedScrollView(this)')==2,  # scrollPage + dialogScroll
 'radio standar ber-ID': 'r.setId(View.generateViewId())' in s and 'setButtonDrawable(null)' not in s,
 'tanpa prefix radio custom': '"●  "' not in s and '"☑  "' not in s,
 'track switch terlihat': 'makeSwitch(title, checked, pal.muted, pal.border)' in s and 'new int[]{pal.accent, offTrack}' in s,
 'status inline otomasi': 'setStatus.accept(' in s,
 'scrollPage buram+clip': 'sv.setBackgroundColor(opaque(pal.bg))' in s and 'column.setBackgroundColor(opaque(pal.bg))' in s,
 'card buram': 'setCardBackgroundColor(opaque(pal.surface))' in s and 'setCardBackgroundColor(pal.surface)' not in s,
}
for k,v in checks.items(): print(('OK ' if v else 'FAIL ')+k)
sys.exit(0 if all(checks.values()) else 1)
