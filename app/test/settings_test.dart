import 'dart:async';
import 'dart:io';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:kite/settings_page.dart';
import 'package:kite/store.dart';
import 'package:shared_preferences/shared_preferences.dart';

/// Run with --update-goldens: the pictures (test/shots) are for looking at.
void main() {
  for (final (lang, dark, size) in [('fa', true, const Size(390, 1100)), ('en', false, const Size(960, 540))]) {
    testWidgets('settings in $lang', (tester) async {
      tester.view.physicalSize = size;
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.reset);
      await tester.runAsync(() async {
        final font = File('fonts/Vazirmatn-Regular.ttf').readAsBytesSync();
        await (FontLoader('Vazirmatn')..addFont(Future.value(ByteData.sublistView(font)))).load();
        await (FontLoader('MaterialIcons')..addFont(rootBundle.load('fonts/MaterialIcons-Regular.otf'))).load();
      });
      SharedPreferences.setMockInitialValues({});
      await Store.init();

      var countries = <String>[];
      var logAll = false;
      final download = Completer<void>();
      tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(const MethodChannel('kite/core'), (call) async {
        switch (call.method) {
          case 'getSettings':
            return {'countries': countries, 'logAll': logAll, 'geoUpdated': countries.isEmpty ? 0 : 1798800000000};
          case 'getSplit':
            return {'mode': 'all', 'apps': <String>[]};
          case 'countryName':
            return (call.arguments as List).first;
          case 'setCountries':
            await download.future;
            countries = List<String>.from(call.arguments as List);
          case 'setLogAll':
            logAll = call.arguments as bool;
        }
        return null;
      });

      await tester.pumpWidget(MaterialApp(
        debugShowCheckedModeBanner: false,
        theme: ThemeData(fontFamily: 'Vazirmatn', brightness: dark ? Brightness.dark : Brightness.light),
        home: SettingsPage(
          lang: lang,
          dark: dark,
          onLang: (_) {},
          onTheme: (_) {},
          onShowLog: () {},
          onShowAbout: () {},
        ),
      ));
      await tester.pumpAndSettle();

      // Choosing a country shows that its list is being downloaded.
      await tester.tap(find.text('IR'));
      await tester.pump(const Duration(milliseconds: 300));
      expect(find.byType(CircularProgressIndicator), findsOneWidget);
      await expectLater(find.byType(SettingsPage), matchesGoldenFile('shots/$lang-downloading.png'));
      download.complete();
      await tester.pumpAndSettle();
      expect(countries, ['ir']);
      expect(find.byType(CircularProgressIndicator), findsNothing);
      await expectLater(find.byType(SettingsPage), matchesGoldenFile('shots/$lang.png'));

      // Only critical logs by default; switching it off logs everything.
      final log = find.widgetWithIcon(SwitchListTile, Icons.filter_alt_outlined);
      await tester.scrollUntilVisible(log, 200, scrollable: find.byType(Scrollable).first);
      await tester.pumpAndSettle();
      expect(tester.widget<SwitchListTile>(log).value, isTrue);
      await tester.tap(log);
      await tester.pumpAndSettle();
      expect(logAll, isTrue);
    });
  }
}
