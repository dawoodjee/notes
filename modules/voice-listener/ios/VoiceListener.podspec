Pod::Spec.new do |s|
  s.name           = 'VoiceListener'
  s.version        = '1.0.0'
  s.summary        = 'Speech to text, only on the device'
  s.license        = 'MIT'
  s.author         = 'Notes'
  s.homepage       = 'https://github.com/dawoodjee/notes'
  s.platforms      = { :ios => '15.1' }
  s.source         = { :git => '' }
  s.static_framework = true
  s.dependency 'ExpoModulesCore'
  s.swift_version = '5.9'
  s.source_files = '**/*.swift'
end
