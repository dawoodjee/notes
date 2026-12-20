Pod::Spec.new do |s|
  s.name           = 'AppShortcuts'
  s.version        = '1.0.0'
  s.summary        = 'Keyboard shortcuts for the notes app on iPad'
  s.license        = 'MIT'
  s.author         = 'open-notes'
  s.homepage       = 'https://github.com/dawoodjee/open-notes'
  s.platforms      = { :ios => '15.1' }
  s.source         = { :git => '' }
  s.static_framework = true
  s.dependency 'ExpoModulesCore'
  s.source_files = '**/*.swift'
end
