import type { CSVLabels, PDFTranslations } from "@/lib/utils/export";

type Translate = (key: string) => string;

const FLUIDS = ["water", "coffee", "tea", "juice", "alcohol", "other"];
const VOLUMES = ["small", "medium", "large"];

/** The texts of some codes: names(t, "fluid", ["tea"]) is { tea: "Tea" }. */
const names = (t: Translate, prefix: string, codes: string[]) =>
  Object.fromEntries(codes.map((code) => [code, t(`${prefix}.${code}`)]));

/** The PDF report's texts, in the language of `t`. */
export function pdfLabels(t: Translate): PDFTranslations {
  return {
    title: t("pdf.title"),
    generatedBy: t("pdf.generatedBy"),
    generatedOn: t("pdf.generatedOn"),
    page: t("pdf.page"),
    of: t("pdf.of"),
    time: t("pdf.time"),
    fluidIntake: t("pdf.fluidIntake"),
    type: t("pdf.type"),
    ml: t("pdf.ml"),
    voidVolume: t("pdf.voidVolume"),
    urineLeaks: t("pdf.urineLeaks"),
    drops: t("pdf.drops"),
    moderate: t("pdf.moderate"),
    full: t("pdf.full"),
    urgency: t("pdf.urgency"),
    pain: t("pdf.pain"),
    notes: t("pdf.notes"),
    dailyTotal: t("pdf.dailyTotal"),
    voids: { one: t("pdf.voids.one"), other: t("pdf.voids.other") },
    leaks: { one: t("pdf.leaks.one"), other: t("pdf.leaks.other") },
    withPain: t("pdf.withPain"),
    disclaimer: t("disclaimer.text"),
    fluidTypes: names(t, "pdf.fluidTypes", FLUIDS) as PDFTranslations["fluidTypes"],
    volumes: names(t, "pdf.volumes", VOLUMES) as PDFTranslations["volumes"],
  };
}

/** The CSV's column names and values, in the language of `t`. */
export function csvLabels(t: Translate): CSVLabels {
  return {
    headers: [
      "id", "type", "timestamp", "date", "time", "volume", "volumeMl",
      "urgency", "hadLeak", "hadPain", "drinkType", "amountMl", "severity",
      "activity", "notes",
    ].map((key) => t(`csv.headers.${key}`)) as CSVLabels["headers"],
    yes: t("common.yes"),
    no: t("common.no"),
    values: {
      type: names(t, "csv.types", ["urination", "fluid", "leak"]),
      volume: names(t, "pdf.volumes", VOLUMES),
      drinkType: names(t, "fluid", FLUIDS),
      severity: names(t, "leak", ["drops", "moderate", "full"]),
      activity: names(t, "leak.activities", [
        "coughing", "sneezing", "laughing", "exercise", "lifting",
        "standing", "walking", "sleeping", "other",
      ]),
    },
  };
}
