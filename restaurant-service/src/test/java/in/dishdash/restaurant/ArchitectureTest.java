package in.dishdash.restaurant;

import com.tngtech.archunit.core.importer.ImportOption.DoNotIncludeTests;
import com.tngtech.archunit.junit.AnalyzeClasses;
import in.dishdash.common.testing.ArchitectureRules;

@AnalyzeClasses(packages = "in.dishdash.restaurant", importOptions = DoNotIncludeTests.class)
class ArchitectureTest implements ArchitectureRules {}
