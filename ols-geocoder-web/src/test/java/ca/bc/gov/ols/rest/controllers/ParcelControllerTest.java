package ca.bc.gov.ols.rest.controllers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.validation.BeanPropertyBindingResult;

import ca.bc.gov.ols.geocoder.GeocoderFactory;
import ca.bc.gov.ols.geocoder.IGeocoder;
import ca.bc.gov.ols.geocoder.api.SharedParameters;
import ca.bc.gov.ols.geocoder.api.data.SiteAddress;
import ca.bc.gov.ols.geocoder.data.ISite;
import ca.bc.gov.ols.geocoder.rest.OlsResponse;
import ca.bc.gov.ols.geocoder.rest.PidsResponse;
import ca.bc.gov.ols.geocoder.rest.controllers.ParcelController;

@Tag("Prod")
class ParcelControllerTest {
	private ParcelController controller;
	private IGeocoder geocoder;
	private SharedParameters params;
	private BeanPropertyBindingResult bindingResult;

	@BeforeEach
	void setUp() throws Exception {
		GeocoderFactory factory = new GeocoderFactory();
		factory.setUnitTestMode("TRUE");
		geocoder = factory.getGeocoder();
		controller = new ParcelController();
		SiteControllerTest.setPrivateField(controller, "geocoder", geocoder);
		params = new SharedParameters();
		bindingResult = new BeanPropertyBindingResult(params, "params");
	}

	@Test
	void returnsPidsForKnownSite() {
		OlsResponse response = controller.getPids(
				"00000000-0000-0000-0000-000000004002", params, bindingResult);

		PidsResponse pids = assertInstanceOf(PidsResponse.class, response.getResponseObj());
		assertEquals("028726014", pids.getPids());
	}

	@Test
	void returnsEmptyPidsForUnknownSite() {
		OlsResponse response = controller.getPids(
				"00000000-0000-0000-0000-000000009999", params, bindingResult);

		PidsResponse pids = assertInstanceOf(PidsResponse.class, response.getResponseObj());
		assertNull(pids.getSiteUuid());
		assertNull(pids.getPids());
	}

	@Test
	void returnsPidAddressResultsAndMetadata() {
		OlsResponse response = controller.getAddresses(
				"bad,028726014,123456789", params, bindingResult);

		SiteAddress[] addresses = assertInstanceOf(SiteAddress[].class, response.getResponseObj());
		assertEquals(3, addresses.length);
		assertEquals("bad", addresses[0].getPid());
		assertEquals("Invalid PID: bad. A PID must contain exactly 9 digits.", addresses[0].getError());
		assertEquals("028726014", addresses[1].getPid());
		assertNull(addresses[1].getError());
		assertEquals("123456789", addresses[2].getPid());
		assertEquals("No civic address was found for PID: 123456789", addresses[2].getError());
		assertEquals("utf-8", response.getExtraInfo("encoding"));
		assertNotNull(response.getExtraInfo("searchTimestamp"));
		assertEquals(ca.bc.gov.ols.geocoder.config.GeocoderConfig.VERSION,
				response.getExtraInfo("version"));
	}

	@Test
	void datastoreLooksUpSitesByPid() {
		assertNotNull(geocoder.getDatastore().getRawSiteByPid("028726014"));
		assertNull(geocoder.getDatastore().getRawSiteByPid("999999999"));

		SiteAddress address = geocoder.getDatastore().getSiteByPid("028726014",
				ca.bc.gov.ols.geocoder.data.enumTypes.LocationDescriptor.ANY, 0);
		assertNotNull(address);
		assertEquals("028726014", address.getPid());
		assertNull(geocoder.getDatastore().getSiteByPid("999999999",
				ca.bc.gov.ols.geocoder.data.enumTypes.LocationDescriptor.ANY, 0));
	}

	@Test
	void returnsAllAddressesForEachPidWithoutDuplicatingRepeatedSitePids() {
		ISite firstSite = geocoder.getDatastore().getRawSiteByPid("028726014");
		ISite secondSite = geocoder.getDatastore().getRawSiteByPid("028726015");
		setSitesByPid("007051981", Arrays.asList(null, firstSite, secondSite));
		setSitesByPid("111111111", List.of(firstSite));

		OlsResponse response = controller.getAddresses(
				"bad, 007051981, 111111111, 123456789", params, bindingResult);
		SiteAddress[] addresses = assertInstanceOf(SiteAddress[].class, response.getResponseObj());

		assertEquals(5, addresses.length);
		assertEquals("bad", addresses[0].getPid());
		assertNotNull(addresses[0].getError());
		Set<String> siteIds = Arrays.stream(addresses)
				.filter(address -> "007051981".equals(address.getPid()))
				.peek(address -> assertNull(address.getError()))
				.map(SiteAddress::getSiteID)
				.collect(Collectors.toSet());
		assertEquals(Set.of(firstSite.getUuid().toString(), secondSite.getUuid().toString()), siteIds);
		assertEquals(2, Arrays.stream(addresses)
				.filter(address -> "007051981".equals(address.getPid())).count());
		assertEquals("111111111", addresses[3].getPid());
		assertEquals(firstSite.getUuid().toString(), addresses[3].getSiteID());
		assertEquals("123456789", addresses[4].getPid());
		assertNotNull(addresses[4].getError());
		assertEquals(0, geocoder.getDatastore().getSitesByPid("999999999",
				ca.bc.gov.ols.geocoder.data.enumTypes.LocationDescriptor.ANY, 0).size());
	}

	@SuppressWarnings("unchecked")
	private void setSitesByPid(String pid, List<ISite> sites) {
		try {
			Field field = geocoder.getDatastore().getClass().getDeclaredField("sitesByPid");
			field.setAccessible(true);
			((Map<String, List<ISite>>)field.get(geocoder.getDatastore())).put(pid, sites);
		} catch(ReflectiveOperationException e) {
			throw new AssertionError("Unable to set PID lookup test data", e);
		}
	}

	@Test
	void pidEndpointsHandleDummyGeocoderWithoutDatastore() throws Exception {
		GeocoderFactory factory = new GeocoderFactory();
		factory.setDummyMode("TRUE");
		IGeocoder dummyGeocoder = factory.getGeocoder();
		SiteControllerTest.setPrivateField(controller, "geocoder", dummyGeocoder);

		OlsResponse pidsResponse = controller.getPids(
				"00000000-0000-0000-0000-000000004002", params, bindingResult);
		PidsResponse pids = assertInstanceOf(PidsResponse.class, pidsResponse.getResponseObj());
		assertNull(pids.getSiteUuid());

		OlsResponse addressesResponse = controller.getAddresses("123456789", params, bindingResult);
		SiteAddress[] addresses = assertInstanceOf(SiteAddress[].class, addressesResponse.getResponseObj());
		assertEquals("No civic address was found for PID: 123456789", addresses[0].getError());
		assertEquals("", addressesResponse.getExtraInfo("disclaimer"));
	}
}
