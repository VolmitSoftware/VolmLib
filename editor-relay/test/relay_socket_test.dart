@Tags(<String>['socket'])
library;

import 'package:test/test.dart';

import 'editor_cases.dart';
import 'react_cases.dart';
import 'relay_harness.dart';

/// The cases of `relay_service_test.dart` through a listener on a free
/// loopback port.
void main() {
  group('editors', () => editorCases(HttpHarness.listen));
  group('React', () => reactCases(HttpHarness.listen));
}
