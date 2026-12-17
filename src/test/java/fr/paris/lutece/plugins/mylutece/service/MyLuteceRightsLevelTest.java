/*
 * Copyright (c) 2002-2026, City of Paris
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
 *
 *  1. Redistributions of source code must retain the above copyright notice
 *     and the following disclaimer.
 *
 *  2. Redistributions in binary form must reproduce the above copyright notice
 *     and the following disclaimer in the documentation and/or other materials
 *     provided with the distribution.
 *
 *  3. Neither the name of 'Mairie de Paris' nor 'Lutece' nor the names of its
 *     contributors may be used to endorse or promote products derived from
 *     this software without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 *"
 * License 1.0
 */
package fr.paris.lutece.plugins.mylutece.service;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import fr.paris.lutece.portal.business.right.RightHome;
import fr.paris.lutece.test.LuteceTestCase;
import fr.paris.lutece.util.sql.DAOUtil;

/**
 * The descriptor and the installation script give each right of the plugin the same level : a right registered from the
 * descriptor (plugin installed from the back office) and a right installed by Liquibase are assigned alike. An upgrade
 * changeset only makes a right stricter (LUT-36173)
 */
public class MyLuteceRightsLevelTest extends LuteceTestCase
{
    private static final String DESCRIPTOR = "webapp/WEB-INF/plugins/mylutece.xml";
    private static final String INIT_SCRIPT = "src/sql/plugins/mylutece/core/init_core_mylutece.sql";
    private static final String UPGRADE_SCRIPT = "src/sql/plugins/mylutece/upgrade/update_db_mylutece-5.0.1-5.1.0.sql";
    private static final String CHANGESET_RIGHT_LEVEL = "mylutece:update_db_mylutece-5.0.1-5.1.0.sql-right-level-authentication-filter";
    private static final String RIGHT_AUTHENTICATION_FILTER = "MYLUTECE_MANAGE_AUTHENTICATION_FILTER";
    private static final int FORMER_LEVEL = 3;

    /**
     * The descriptor, the installation script and the installed right have the same level
     */
    @Test
    public void testDescriptorAndInstallationScriptGiveTheSameLevel( ) throws Exception
    {
        String strInitScript = new String( Files.readAllBytes( Paths.get( INIT_SCRIPT ) ), StandardCharsets.UTF_8 );

        for ( Map.Entry<String, Integer> entry : readDescriptorLevels( ).entrySet( ) )
        {
            Matcher matcher = Pattern.compile( "\\('" + Pattern.quote( entry.getKey( ) ) + "'\\s*,\\s*'[^']*'\\s*,\\s*(\\d+)\\s*," ).matcher( strInitScript );
            assertTrue( "right " + entry.getKey( ) + " in " + INIT_SCRIPT, matcher.find( ) );
            assertEquals( entry.getValue( ).intValue( ), Integer.parseInt( matcher.group( 1 ) ), "level of the right " + entry.getKey( ) + " in " + INIT_SCRIPT );
            assertEquals( entry.getValue( ).intValue( ), RightHome.findByPrimaryKey( entry.getKey( ) ).getLevel( ), "installed level of the right " + entry.getKey( ) );
        }
    }

    /**
     * The upgrade changeset gives the level of the descriptor to the authentication filter right registered at the former
     * level 3, and only makes it stricter
     */
    @Test
    public void testUpgradeScriptMakesTheAuthenticationFilterRightStricter( ) throws Exception
    {
        String strSql = readChangeset( UPGRADE_SCRIPT, CHANGESET_RIGHT_LEVEL );
        int nLevel = readDescriptorLevels( ).get( RIGHT_AUTHENTICATION_FILTER );
        assertFalse( "the changeset only updates core_admin_right", strSql.toLowerCase( ).matches( "(?s).*(insert|delete|core_user_right).*" ) );
        assertTrue( "the changeset makes the right stricter, never more permissive", nLevel < FORMER_LEVEL );

        try
        {
            setRightLevel( RIGHT_AUTHENTICATION_FILTER, FORMER_LEVEL );
            execute( strSql );
            assertEquals( nLevel, RightHome.findByPrimaryKey( RIGHT_AUTHENTICATION_FILTER ).getLevel( ), "level of the right after the upgrade" );

            // A right already at the level of the descriptor is left as it is
            execute( strSql );
            assertEquals( nLevel, RightHome.findByPrimaryKey( RIGHT_AUTHENTICATION_FILTER ).getLevel( ), "level of the right after a second run" );
        }
        finally
        {
            setRightLevel( RIGHT_AUTHENTICATION_FILTER, nLevel );
        }
    }

    private static Map<String, Integer> readDescriptorLevels( ) throws Exception
    {
        Map<String, Integer> mapLevels = new LinkedHashMap<>( );
        NodeList features = DocumentBuilderFactory.newInstance( ).newDocumentBuilder( ).parse( new File( DESCRIPTOR ) )
                .getElementsByTagName( "admin-feature" );

        for ( int i = 0; i < features.getLength( ); i++ )
        {
            Element feature = (Element) features.item( i );
            mapLevels.put( feature.getElementsByTagName( "feature-id" ).item( 0 ).getTextContent( ).trim( ),
                    Integer.valueOf( feature.getElementsByTagName( "feature-level" ).item( 0 ).getTextContent( ).trim( ) ) );
        }
        assertFalse( "rights of the descriptor", mapLevels.isEmpty( ) );

        return mapLevels;
    }

    private static String readChangeset( String strFile, String strChangeset ) throws Exception
    {
        String strScript = new String( Files.readAllBytes( Paths.get( strFile ) ), StandardCharsets.UTF_8 );
        Matcher matcher = Pattern.compile( "-- changeset " + Pattern.quote( strChangeset ) + "\\b[^\\n]*\\n(.*?)(?=\\n-- changeset |\\z)", Pattern.DOTALL )
                .matcher( strScript );
        assertTrue( "changeset " + strChangeset + " in " + strFile, matcher.find( ) );
        return matcher.group( 1 ).replaceAll( "(?m)^--.*$", "" ).trim( );
    }

    private static void execute( String strSql )
    {
        for ( String strStatement : strSql.split( ";" ) )
        {
            if ( !strStatement.isBlank( ) )
            {
                try ( DAOUtil daoUtil = new DAOUtil( strStatement.trim( ) ) )
                {
                    daoUtil.executeUpdate( );
                }
            }
        }
    }

    private static void setRightLevel( String strRight, int nLevel )
    {
        try ( DAOUtil daoUtil = new DAOUtil( "UPDATE core_admin_right SET level_right = ? WHERE id_right = ?" ) )
        {
            daoUtil.setInt( 1, nLevel );
            daoUtil.setString( 2, strRight );
            daoUtil.executeUpdate( );
        }
    }
}
