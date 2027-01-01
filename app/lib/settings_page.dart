import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import 'apps_page.dart';
import 'core.dart';
import 'i18n.dart';
import 'store.dart';

/// Regional-indicator flag emoji for a two-letter country code.
String flagEmoji(String cc) {
  if (cc.length != 2) return '';
  return String.fromCharCodes(cc.toUpperCase().codeUnits.map((c) => 0x1F1E6 + c - 65));
}

/// Everything that isn't needed for connecting, off the main page. Changes
/// are saved at once; the main page reconnects afterwards if needed.
class SettingsPage extends StatefulWidget {
  const SettingsPage({
    super.key,
    required this.lang,
    required this.dark,
    required this.onLang,
    required this.onTheme,
    required this.onShowLog,
    required this.onShowAbout,
  });

  final String lang;
  final bool dark;
  final ValueChanged<String> onLang;
  final ValueChanged<bool> onTheme;
  final VoidCallback onShowLog;
  final VoidCallback onShowAbout;

  @override
  State<SettingsPage> createState() => _SettingsPageState();
}

class _SettingsPageState extends State<SettingsPage> {
  static const _countries = ['ir', 'cn', 'ru'];

  late String lang = widget.lang;
  late bool dark = widget.dark;
  bool syncOnStart = Store.getBool('syncOnStart', fallback: true);
  bool loaded = false;
  List<String> direct = [];
  bool logAll = false;
  int geoUpdated = 0;
  String splitMode = 'all';
  final names = <String, String>{};

  String downloading = ''; // country whose lists are being downloaded
  bool updating = false;
  String error = '';

  bool get _busy => downloading.isNotEmpty || updating;

  String t(String key, [List<Object?> args = const []]) => tr(lang, key, args);

  @override
  void initState() {
    super.initState();
    _load();
    _loadNames();
  }

  Future<void> _load() async {
    final s = await Core.getSettings();
    final split = await Core.getSplit();
    if (!mounted) return;
    setState(() {
      loaded = true;
      direct = s.countries;
      logAll = s.logAll;
      geoUpdated = s.geoUpdated;
      splitMode = split.mode;
    });
  }

  Future<void> _loadNames() async {
    for (final c in _countries) {
      final name = await Core.countryName(c.toUpperCase(), lang);
      if (mounted) setState(() => names[c] = name);
    }
  }

  Future<void> _run(Future<void> Function() action) async {
    try {
      await action();
    } catch (e) {
      if (mounted) setState(() => error = e is PlatformException ? (e.message ?? e.code) : '$e');
    }
    if (!mounted) return;
    setState(() {
      downloading = '';
      updating = false;
    });
    await _load();
  }

  void _toggleCountry(String c, bool on) {
    setState(() {
      error = '';
      if (on) downloading = c;
    });
    _run(() => Core.setCountries(on ? [...direct, c] : direct.where((x) => x != c).toList()));
  }

  void _updateLists() {
    setState(() {
      error = '';
      updating = true;
    });
    _run(Core.updateGeo);
  }

  Future<void> _pickLanguage() async {
    final l = await showDialog<String>(
      context: context,
      builder: (ctx) => SimpleDialog(
        title: Text(t('language')),
        children: [
          for (final (code, label) in languages)
            SimpleDialogOption(
              onPressed: () => Navigator.pop(ctx, code),
              child: Text(label, style: TextStyle(fontWeight: code == lang ? FontWeight.bold : null)),
            ),
        ],
      ),
    );
    if (l == null) return;
    setState(() => lang = l);
    widget.onLang(l);
    await _loadNames();
  }

  Future<void> _openApps() async {
    await Navigator.of(context).push(MaterialPageRoute<void>(builder: (_) => AppsPage(t: t)));
    await _load();
  }

  Widget _section(List<Widget> children) => Padding(
        padding: const EdgeInsets.only(bottom: 16),
        child: Card(margin: EdgeInsets.zero, clipBehavior: Clip.antiAlias, child: Column(children: children)),
      );

  /// Below the countries: download progress, an error, or the lists' date.
  Widget _geoStatus() {
    final theme = Theme.of(context);
    if (downloading.isNotEmpty) {
      return ListTile(
        leading: const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2)),
        title: Text('${t('geoDownloading')} (${names[downloading] ?? downloading})'),
      );
    }
    final at = DateTime.fromMillisecondsSinceEpoch(geoUpdated).toString().substring(0, 16);
    return Column(children: [
      if (error.isNotEmpty)
        ListTile(
          leading: Icon(Icons.error_outline, color: theme.colorScheme.error),
          title: Text(error, style: TextStyle(color: theme.colorScheme.error, fontSize: 12)),
        ),
      if (direct.isNotEmpty)
        ListTile(
          enabled: !_busy,
          leading: updating
              ? const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2))
              : const Icon(Icons.refresh),
          title: Text(updating ? t('geoUpdating') : t('geoUpdate')),
          subtitle: geoUpdated > 0 ? Text('${t('geoUpdated')}: \u2066$at\u2069') : null,
          onTap: _updateLists,
        ),
    ]);
  }

  @override
  Widget build(BuildContext context) {
    final languageName = languages.firstWhere((l) => l.$1 == lang, orElse: () => languages.first).$2;
    return Directionality(
      // Persian and Arabic labels mixed with "VPN" read wrongly otherwise.
      textDirection: lang == 'fa' || lang == 'ar' ? TextDirection.rtl : TextDirection.ltr,
      child: Scaffold(
        appBar: AppBar(title: Text(t('settings'))),
        body: Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 560),
            child: ListView(padding: const EdgeInsets.fromLTRB(16, 8, 16, 32), children: [
              _section([
                ListTile(leading: const Icon(Icons.public), title: Text(t('directSites'))),
                for (final c in _countries)
                  SwitchListTile(
                    autofocus: c == _countries.first,
                    secondary: Text(flagEmoji(c), style: const TextStyle(fontSize: 22)),
                    title: Text(names[c] ?? c.toUpperCase()),
                    value: direct.contains(c) || downloading == c,
                    onChanged: !loaded || _busy ? null : (v) => _toggleCountry(c, v),
                  ),
                _geoStatus(),
              ]),
              _section([
                ListTile(
                  leading: const Icon(Icons.apps),
                  title: Text(t('perAppVpn')),
                  subtitle: Text(t(switch (splitMode) {
                    'only' => 'onlySelected',
                    'except' => 'exceptSelected',
                    _ => 'allApps',
                  })),
                  trailing: const Icon(Icons.chevron_right),
                  onTap: _openApps,
                ),
                ListTile(
                  leading: const Icon(Icons.shield_outlined),
                  title: Text(t('alwaysOnVpn')),
                  subtitle: Text(t('alwaysOnVpnHint')),
                  trailing: const Icon(Icons.chevron_right),
                  onTap: Core.openAlwaysOnSettings,
                ),
                SwitchListTile(
                  secondary: const Icon(Icons.sync),
                  title: Text(t('syncOnStart')),
                  value: syncOnStart,
                  onChanged: (v) {
                    setState(() => syncOnStart = v);
                    Store.setBool('syncOnStart', v);
                  },
                ),
              ]),
              _section([
                ListTile(
                  leading: const Icon(Icons.translate),
                  title: Text(t('language')),
                  subtitle: Text(languageName),
                  onTap: _pickLanguage,
                ),
                SwitchListTile(
                  secondary: const Icon(Icons.dark_mode_outlined),
                  title: Text(t('dark')),
                  value: dark,
                  onChanged: (v) {
                    setState(() => dark = v);
                    widget.onTheme(v);
                  },
                ),
              ]),
              _section([
                SwitchListTile(
                  secondary: const Icon(Icons.filter_alt_outlined),
                  title: Text(t('logCriticalOnly')),
                  value: !logAll,
                  onChanged: !loaded
                      ? null
                      : (v) {
                          setState(() => logAll = !v);
                          Core.setLogAll(!v);
                        },
                ),
                ListTile(leading: const Icon(Icons.terminal), title: Text(t('showLog')), onTap: widget.onShowLog),
                ListTile(leading: const Icon(Icons.info_outline), title: Text(t('about')), onTap: widget.onShowAbout),
              ]),
            ]),
          ),
        ),
      ),
    );
  }
}
