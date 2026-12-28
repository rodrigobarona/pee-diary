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

test("answers as recorded where the time zone does not matter", () => {
  expectContractFile(
    "cases/shared.json",
    buildSharedContract((settings) => { mockDevice = settings; })
  );
});

test("the native apps have the same texts", () => {
  for (const [name, strings] of Object.entries(buildStrings())) {
    expectContractFile(`strings/${name}.json`, strings);
  }
});
