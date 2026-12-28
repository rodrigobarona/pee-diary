/** @jest-environment-options {"timezone": "America/New_York"} */
import { buildZoneContract, expectContractFile, type DeviceSettings } from "./build-contract";

let mockDevice: DeviceSettings = { regionCode: null, uses24hourClock: null, firstWeekday: null };
jest.mock("expo-localization", () => ({
  getLocales: () => [{ languageCode: "en", regionCode: mockDevice?.regionCode ?? null }],
  getCalendars: () => [mockDevice ?? {}],
}));

test("answers as recorded in America/New_York", () => {
  expect(Intl.DateTimeFormat().resolvedOptions().timeZone).toBe("America/New_York");
  expectContractFile(
    "cases/new-york.json",
    buildZoneContract("America/New_York", (settings) => { mockDevice = settings; })
  );
});
