/*
 * Portions of this software was developed by employees of the National Institute
 * of Standards and Technology (NIST), an agency of the Federal Government and is
 * being made available as a public service. Pursuant to title 17 United States
 * Code Section 105, works of NIST employees are not subject to copyright
 * protection in the United States. This software may be subject to foreign
 * copyright. Permission in the United States and in foreign countries, to the
 * extent that NIST may hold copyright, to use, copy, modify, create derivative
 * works, and distribute this software and its documentation without fee is hereby
 * granted on a non-exclusive basis, provided that this notice and disclaimer
 * of warranty appears in all copies.
 *
 * THE SOFTWARE IS PROVIDED 'AS IS' WITHOUT ANY WARRANTY OF ANY KIND, EITHER
 * EXPRESSED, IMPLIED, OR STATUTORY, INCLUDING, BUT NOT LIMITED TO, ANY WARRANTY
 * THAT THE SOFTWARE WILL CONFORM TO SPECIFICATIONS, ANY IMPLIED WARRANTIES OF
 * MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE, AND FREEDOM FROM
 * INFRINGEMENT, AND ANY WARRANTY THAT THE DOCUMENTATION WILL CONFORM TO THE
 * SOFTWARE, OR ANY WARRANTY THAT THE SOFTWARE WILL BE ERROR FREE.  IN NO EVENT
 * SHALL NIST BE LIABLE FOR ANY DAMAGES, INCLUDING, BUT NOT LIMITED TO, DIRECT,
 * INDIRECT, SPECIAL OR CONSEQUENTIAL DAMAGES, ARISING OUT OF, RESULTING FROM,
 * OR IN ANY WAY CONNECTED WITH THIS SOFTWARE, WHETHER OR NOT BASED UPON WARRANTY,
 * CONTRACT, TORT, OR OTHERWISE, WHETHER OR NOT INJURY WAS SUSTAINED BY PERSONS OR
 * PROPERTY OR OTHERWISE, AND WHETHER OR NOT LOSS WAS SUSTAINED FROM, OR AROSE OUT
 * OF THE RESULTS OF, OR USE OF, THE SOFTWARE OR SERVICES PROVIDED HEREUNDER.
 */

package gov.nist.secauto.oscal.lib.profile.resolver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.fail;

import gov.nist.secauto.metaschema.binding.io.DefaultBoundLoader;
import gov.nist.secauto.metaschema.binding.io.Format;
import gov.nist.secauto.metaschema.binding.io.ISerializer;
import gov.nist.secauto.metaschema.model.common.metapath.DynamicContext;
import gov.nist.secauto.metaschema.model.common.metapath.StaticContext;
import gov.nist.secauto.oscal.lib.OscalBindingContext;
import gov.nist.secauto.oscal.lib.model.Catalog;
import gov.nist.secauto.oscal.lib.model.Profile;
import gov.nist.secauto.oscal.lib.profile.resolver.selection.ImportCycleException;

import net.sf.saxon.s9api.Processor;
import net.sf.saxon.s9api.SaxonApiException;
import net.sf.saxon.s9api.XsltCompiler;
import net.sf.saxon.s9api.XsltExecutable;
import net.sf.saxon.s9api.XsltTransformer;

import org.assertj.core.api.Assertions;
import org.hamcrest.CoreMatchers;
import org.hamcrest.MatcherAssert;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.xmlunit.assertj3.XmlAssert;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.transform.Source;
import javax.xml.transform.stream.StreamSource;

import edu.umd.cs.findbugs.annotations.NonNull;

class ProfileResolutionTests {
  private static final String XSLT_PATH = "oscal/src/utils/resolver-pipeline/oscal-profile-test-helper.xsl";
  private static final String PROFILE_UNIT_TEST_PATH
      = "oscal/src/specifications/profile-resolution/profile-resolution-examples";
  private static final String JUNIT_TEST_PATH = "src/test/resources";
  private static final String PROFILE_EXPECTED_PATH = PROFILE_UNIT_TEST_PATH + "/output-expected";

  private static ProfileResolver profileResolver;
  private static Processor processor;
  private static XsltExecutable compairisonXslt;

  @BeforeAll
  static void setup() throws SaxonApiException {
    DynamicContext context = new StaticContext().newDynamicContext();
    context.setDocumentLoader(new DefaultBoundLoader(OscalBindingContext.instance()));
    profileResolver = new ProfileResolver();
    profileResolver.setDynamicContext(context);

    processor = new Processor(false);
    XsltCompiler comp = processor.newXsltCompiler();
    compairisonXslt = comp.compile(new StreamSource(new File(XSLT_PATH)));
  }

  public static Processor getProcessor() {
    return processor;
  }

  public static XsltExecutable getCompairisonXslt() {
    return compairisonXslt;
  }

  public static ProfileResolver getProfileResolver() {
    return profileResolver;
  }

  private static Catalog resolveProfile(@NonNull Path profileFile)
      throws FileNotFoundException, IOException, ProfileResolutionException {
    return (Catalog) getProfileResolver().resolveProfile(profileFile).getValue();
  }

  private static Catalog resolveProfile(@NonNull File profileFile)
      throws FileNotFoundException, IOException, ProfileResolutionException {
    return (Catalog) getProfileResolver().resolveProfile(profileFile).getValue();
  }

  private static Catalog resolveProfile(@NonNull URL profileUrl)
      throws IOException, ProfileResolutionException, URISyntaxException {
    return (Catalog) getProfileResolver().resolveProfile(profileUrl).getValue();
  }

  /**
   * Transform the source to normalize content for test comparison.
   *
   * @param source
   *          the source to normalize
   * @return the transformed content
   * @throws SaxonApiException
   *           if an error occurs while performing the transformation
   */
  private static String transformXml(Source source) throws SaxonApiException {
    net.sf.saxon.s9api.Serializer out = getProcessor().newSerializer();
    out.setOutputProperty(net.sf.saxon.s9api.Serializer.Property.METHOD, "xml");
    // out.setOutputProperty(net.sf.saxon.s9api.Serializer.Property.INDENT, "yes");
    StringWriter writer = new StringWriter();
    out.setOutputWriter(writer);
    XsltTransformer trans = compairisonXslt.load();
    trans.setSource(source);
    trans.setDestination(out);
    trans.transform();

    return writer.toString();
  }

  @ParameterizedTest
  @CsvFileSource(resources = "/profile-tests.csv", numLinesToSkip = 1)
  void test(String profileName) throws IOException, SaxonApiException {
    performTest(profileName);
  }

  @Test
  void testSingle() throws IOException, SaxonApiException {
    performTest("modify-adds");
  }

  void performTest(String profileName) throws IOException, SaxonApiException {
    String profileLocation = String.format("%s/%s_profile.xml", PROFILE_UNIT_TEST_PATH, profileName);

    File profileFile = new File(profileLocation);

    Catalog catalog = null;
    try {
      catalog = resolveProfile(profileFile);
    } catch (ProfileResolutionException ex) {
      fail(String.format("Resolution of profile '%s' failed. %s", profileFile.getAbsolutePath(),
          ex.getLocalizedMessage()));
    }
    assert catalog != null;

    Assertions.assertThat(catalog.getUuid()).isNotNull();
    Assertions.assertThat(catalog.getMetadata()).isNotNull();
    Assertions.assertThat(catalog.getMetadata().getLastModified()).matches(a -> ZoneOffset.UTC.equals(a.getOffset()));
    Assertions.assertThat(catalog.getMetadata().getLinks()).filteredOn("rel", "source-profile").extracting("href")
        .hasSize(1);
    Assertions.assertThat(catalog.getMetadata().getProps()).filteredOn("name", "resolution-tool").extracting("value")
        .hasSize(1);

    ISerializer<Catalog> serializer = OscalBindingContext.instance().newSerializer(Format.XML, Catalog.class);
    StringWriter writer = new StringWriter();
    serializer.serialize(catalog, writer);

    // OscalBindingContext.instance().newSerializer(Format.YAML,
    // Catalog.class).serialize(catalog,
    // System.out);

    // System.out.println("Pre scrub: " + writer.getBuffer().toString());

    String actual = transformXml(new StreamSource(new StringReader(writer.getBuffer().toString())));
    // System.out.println("Post scrub: "+actual);

    String expectedPath = String.format("%s/%s_profile_RESOLVED.xml", PROFILE_EXPECTED_PATH, profileName);
    String expected = transformXml(new StreamSource(new File(expectedPath)));

    XmlAssert.assertThat(actual).and(expected).ignoreWhitespace().ignoreElementContentWhitespace().areIdentical();
  }

  @Test
  void testBrokenLink() {
    String profileLocation = String.format("%s/broken_profile.xml", PROFILE_UNIT_TEST_PATH);

    File profileFile = new File(profileLocation);

    assertThrows(FileNotFoundException.class, () -> {
      resolveProfile(profileFile);
    });
  }

  @Test
  void testCircularLink() {
    String profileLocation = String.format("%s/circular_profile.xml", PROFILE_UNIT_TEST_PATH);

    File profileFile = new File(profileLocation);

    IOException exceptionThrown = assertThrows(IOException.class, () -> {
      resolveProfile(profileFile);
    });

    MatcherAssert.assertThat(exceptionThrown.getCause(), CoreMatchers.instanceOf(ImportCycleException.class));
  }

  @Test
  void testOscalVersion() throws IOException, ProfileResolutionException {
    Path profileFile = Paths.get(JUNIT_TEST_PATH, "content/test-oscal-version-profile.xml");
    assert profileFile != null;
    Catalog catalog = resolveProfile(profileFile);
    assertNotNull(catalog);
    assertEquals("1.0.4", catalog.getMetadata().getOscalVersion());
  }

  @Test
  void testImportResourceRelativeLink() throws IOException, ProfileResolutionException {
    Path profilePath = Paths.get(JUNIT_TEST_PATH, "content/profile-relative-links-resource.xml");
    assert profilePath != null;
    Catalog resolvedCatalog = resolveProfile(profilePath);
    assertNotNull(resolvedCatalog);
  }

  @Test
  void testRemove() throws IOException, ProfileResolutionException, URISyntaxException {
    Path path = Paths.get(JUNIT_TEST_PATH, "content/profile-remove.xml");
    assert path != null;

    Catalog resolvedCatalog = resolveProfile(path);
    assertNotNull(resolvedCatalog);
  }

  @Test
  void testArsModerateProfile() throws IOException, ProfileResolutionException, URISyntaxException {
    URL url = new URL(
        "https://raw.githubusercontent.com/CMSgov/ars-machine-readable/4850049d550772672be855c5551a727aa57eb1bd/ODP-extract/ars-5.0-moderate-profile.xml");

    Catalog resolvedCatalog = resolveProfile(url);

    assertNotNull(resolvedCatalog);
  }

  // Test for https://github.com/usnistgov/liboscal-java/issues/360
  // The issue:
  // 1. Profile imports a catalog using <include-all/>
  // 2. The catalog contains only controls at the top level, no groups.
  // If both criteria are met, controls were added multiple times to the resolved
  // profile because of the promoting controls process, which checks if controls
  // need to be added again.
  @Test
  void testProfileResolverIssue360() throws IOException, ProfileResolutionException, URISyntaxException {
    // Import profile
    Path profilePath = Paths.get(JUNIT_TEST_PATH, "content/issue360-profile.xml");
    assert profilePath != null;

    // Resolve the profile
    Catalog resolvedCatalog = resolveProfile(profilePath);
    assertNotNull(resolvedCatalog);

    // Write resolved profile to XML string
    ISerializer<Catalog> serializer = OscalBindingContext.instance().newSerializer(Format.XML, Catalog.class);
    String profileXMLString;
    try (StringWriter writer = new StringWriter()) {
      serializer.serialize(resolvedCatalog, writer);
      profileXMLString = writer.toString();
    }

    // In XML string, count occurrences of control a1
    Pattern controlAPattern = Pattern.compile("<control[^>]*id=\"a1\"[^>]*>");
    Matcher matcherA = controlAPattern.matcher(profileXMLString);
    int countA = 0;
    while (matcherA.find()) {
      countA++;
    }

    // In XML string, count occurrences of control b1
    Pattern controlBPattern = Pattern.compile("<control[^>]*id=\"b1\"[^>]*>");
    Matcher matcherB = controlBPattern.matcher(profileXMLString);
    int countB = 0;
    while (matcherB.find()) {
      countB++;
    }

    assertEquals(1, countA, "Control a1 should appear only once in resolved profile");
    assertEquals(1, countB, "Control b1 should appear only once in resolved profile");
  }

  // Test for https://github.com/usnistgov/liboscal-java/issues/407
  // Excluded controls must be removed even when they are selected through a parent
  // included with its child controls, and an exclusion with child controls must also
  // remove the descendants of the excluded control.
  @ParameterizedTest
  @CsvSource({
      "issue407-exclude-child-profile.xml, c1 c1.b, c1.a",
      "issue407-exclude-child-matching-profile.xml, c1 c1.a, c1.b",
      "issue407-exclude-with-children-profile.xml, c2, c2.a c2.a-1",
      "issue407-include-all-exclude-with-children-profile.xml, c1 c1.a c1.b c3, c2 c2.a c2.a-1"
  })
  void testExcludeNestedControlsIssue407(String profileName, String included, String excluded)
      throws IOException, ProfileResolutionException {
    Path profilePath = Paths.get(JUNIT_TEST_PATH, "content", profileName);
    assert profilePath != null;

    Catalog resolvedCatalog = resolveProfile(profilePath);
    assertNotNull(resolvedCatalog);

    ISerializer<Catalog> serializer = OscalBindingContext.instance().newSerializer(Format.XML, Catalog.class);
    String catalogXml;
    try (StringWriter writer = new StringWriter()) {
      serializer.serialize(resolvedCatalog, writer);
      catalogXml = writer.toString();
    }

    Set<String> controlIds = new HashSet<>();
    Matcher matcher = Pattern.compile("<control[^>]*\\sid=\"([^\"]+)\"").matcher(catalogXml);
    while (matcher.find()) {
      controlIds.add(matcher.group(1));
    }

    Assertions.assertThat(controlIds)
        .containsAll(Arrays.asList(included.split(" ")))
        .doesNotContainAnyElementsOf(Arrays.asList(excluded.split(" ")));
  }
}
