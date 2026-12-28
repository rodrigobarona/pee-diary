import {
  buildSharedContract,
  buildStrings,
  expectContractFile,
  type DeviceSettings,
} from "./build-contract";

let mockDevice: DeviceSettings = { regionCode: null, uses24hourClock: null, firstWeekday: null };
jest.mock("expo-localization", () => ({
  getLocales: () => [{ languageCode: "en", regionCode: mockDevice?.regionCode ?? null }],
  getCalendars: () => [mockDevice ?? {}],
}));

let mockWritten = "";
jest.mock("expo-file-system/legacy", () => ({
  cacheDirectory: "file:///cache/",
  EncodingType: { UTF8: "utf8" },
  readDirectoryAsync: async () => [],
  deleteAsync: async () => undefined,
  writeAsStringAsync: async (_file: string, text: string) => { mockWritten = text; },
}));
jest.mock("expo-sharing", () => ({ isAvailableAsync: async () => true, shareAsync: async () => undefined }));

test("answers as recorded where the time zone does not matter", async () => {
  expectContractFile(
    "cases/shared.json",
    await buildSharedContract((settings) => { mockDevice = settings; }, () => mockWritten)
  );
});

test("the native apps have the same texts", () => {
  for (const [name, strings] of Object.entries(buildStrings())) {
    expectContractFile(`strings/${name}.json`, strings);
  }
});
